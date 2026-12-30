package app.chobkhat.data.local

import androidx.room.withTransaction
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.core.date.financeTodayDate
import app.chobkhat.core.date.normalizeFinanceDate
import java.util.UUID
import org.json.JSONObject

private data class CommitmentSettlementStamp(
    val dateValue: String,
    val accountId: String,
    val transactionId: String,
    val createdAt: Long
)

/** Creates or replaces one account transaction and its allocations across a plan's installments. */
suspend fun saveBatchInstallmentPayment(
    db: ChobKhatDatabase,
    planRows: List<FinancialCommitmentEntity>,
    account: AccountEntity,
    amountMinor: Long,
    dateValue: String,
    note: String,
    policy: InstallmentPaymentAllocationPolicy,
    existingPaymentId: String? = null,
    manualAllocations: List<InstallmentPaymentAllocation>? = null,
    allowCredit: Boolean = false
) {
    db.withTransaction {
        require(amountMinor > 0L) { "مبلغ پرداخت باید بیشتر از صفر باشد." }
        val normalizedDate = normalizeFinanceDate(dateValue)
        require(normalizedDate.isNotBlank()) { "تاریخ پرداخت معتبر نیست." }
        require((financeDateMillis(normalizedDate) ?: Long.MAX_VALUE) <=
            (financeDateMillis(financeTodayDate()) ?: Long.MIN_VALUE)) { "تاریخ پرداخت نمی‌تواند در آینده باشد." }
        val oldHeader = existingPaymentId?.let { db.financialCommitmentBatchPayments().get(it) }
        val oldAllocations = existingPaymentId?.let { db.financialCommitmentPaymentAllocations().getForPayment(it) }.orEmpty()
        if (existingPaymentId != null) require(oldHeader != null) { "پرداخت چندقسطی پیدا نشد." }

        val oldRows = oldAllocations.mapNotNull { db.financialCommitments().get(it.commitmentId) }
        if (oldHeader != null) {
            val oldDirection = oldRows.firstOrNull()?.direction ?: planRows.firstOrNull()?.direction ?: "pay"
            val oldSigned = if (oldDirection == "receive") oldHeader.amountMinor else -oldHeader.amountMinor
            db.accounts().adjustBalance(oldHeader.accountId, -oldSigned)
            if (oldHeader.transactionId.isNotBlank()) db.transactions().delete(oldHeader.transactionId)
            db.financialCommitmentPaymentAllocations().deleteForPayment(oldHeader.id)
        }

        val currentRows = planRows.mapNotNull { db.financialCommitments().get(it.id) }
        require(currentRows.isNotEmpty()) { "اقساط این برنامه پیدا نشدند." }
        require(currentRows.map { it.direction }.distinct().size == 1) { "جهت اقساط این برنامه یکسان نیست." }
        require(currentRows.map { it.currencyCode }.distinct().size == 1) { "واحد پول اقساط یکسان نیست." }
        val first = currentRows.first()
        require(account.currencyCode == first.currencyCode) { "واحد پول حساب با برنامه اقساط هماهنگ نیست." }

        val targets = currentRows.map { row ->
            val individualPaid = db.financialCommitmentPayments().getForCommitment(row.id).sumOf { it.amountMinor }
            val allocatedPaid = db.financialCommitmentPaymentAllocations().getForCommitment(row.id).sumOf { it.amountMinor }
            val wasInEditedPayment = oldAllocations.any { it.commitmentId == row.id }
            val paymentDateForTarget = if (row.status == "done" && wasInEditedPayment)
                row.settledAt.ifBlank { financeTodayDate() } else financeTodayDate()
            val eligibleTotal = if (row.status == "done" && !wasInEditedPayment) 0L
                else installmentTotalDueMinor(row, paymentDateForTarget, includeSettled = true)
            InstallmentPaymentTarget(
                commitmentId = row.id,
                part = row.part,
                dueDate = row.dueDate,
                remainingMinor = (eligibleTotal - individualPaid - allocatedPaid).coerceAtLeast(0L)
            )
        }
        val allocationResult = if (manualAllocations != null) {
            val validated = validateManualInstallmentAllocations(
                amountMinor, targets, manualAllocations, allowUnallocated = allowCredit
            )
            InstallmentPaymentAllocationResult(
                validated,
                amountMinor - validated.sumOf { it.amountMinor }
            )
        } else {
            allocateInstallmentPayment(amountMinor, targets, policy)
        }
        require(allocationResult.allocations.isNotEmpty()) { "حداقل یک قسط باید از این پرداخت سهم داشته باشد." }
        require(allowCredit || allocationResult.unallocatedMinor == 0L) {
            "مبلغ پرداخت از مجموع مانده اقساط بیشتر است؛ برای نگهداری مازاد، گزینه اعتبار را فعال کن."
        }

        val paymentId = existingPaymentId ?: UUID.randomUUID().toString()
        val transactionId = UUID.randomUUID().toString()
        val signed = if (first.direction == "receive") amountMinor else -amountMinor
        db.transactions().upsert(TransactionEntity(
            transactionId,
            account.id,
            if (first.direction == "receive") "دریافت چند قسط: ${first.title}" else "پرداخت چند قسط: ${first.title}",
            signed,
            financeDateMillis(normalizedDate) ?: error("تاریخ پرداخت معتبر نیست."),
            if (signed > 0L) "income" else "expense",
            JSONObject().put("installmentBatchPaymentId", paymentId).put("date", normalizedDate).toString()
        ))
        db.accounts().adjustBalance(account.id, signed)
        db.financialCommitmentBatchPayments().upsert(
            FinancialCommitmentBatchPaymentEntity(
                id = paymentId,
                amountMinor = amountMinor,
                accountId = account.id,
                dateValue = normalizedDate,
                note = note,
                transactionId = transactionId,
                createdAt = oldHeader?.createdAt ?: System.currentTimeMillis()
            )
        )
        db.financialCommitmentPaymentAllocations().upsertAll(
            allocationResult.allocations.map { allocation ->
                FinancialCommitmentPaymentAllocationEntity(
                    id = UUID.randomUUID().toString(),
                    paymentId = paymentId,
                    commitmentId = allocation.commitmentId,
                    amountMinor = allocation.amountMinor
                )
            }
        )

        (oldAllocations.map { it.commitmentId } + allocationResult.allocations.map { it.commitmentId })
            .distinct().forEach { refreshInstallmentSettlement(db, it) }
    }
}

/** Removes one batch transaction exactly once and recomputes every installment it affected. */
suspend fun deleteBatchInstallmentPayment(db: ChobKhatDatabase, paymentId: String) {
    db.withTransaction {
        val payment = db.financialCommitmentBatchPayments().get(paymentId) ?: return@withTransaction
        val allocations = db.financialCommitmentPaymentAllocations().getForPayment(paymentId)
        val rows = allocations.mapNotNull { db.financialCommitments().get(it.commitmentId) }
        val direction = rows.firstOrNull()?.direction ?: "pay"
        val signed = if (direction == "receive") payment.amountMinor else -payment.amountMinor
        db.accounts().adjustBalance(payment.accountId, -signed)
        if (payment.transactionId.isNotBlank()) db.transactions().delete(payment.transactionId)
        db.financialCommitmentPaymentAllocations().deleteForPayment(paymentId)
        db.financialCommitmentBatchPayments().delete(paymentId)
        allocations.map { it.commitmentId }.distinct().forEach { refreshInstallmentSettlement(db, it) }
    }
}

suspend fun refreshInstallmentSettlement(db: ChobKhatDatabase, commitmentId: String) {
    val row = db.financialCommitments().get(commitmentId) ?: return
    val individual = db.financialCommitmentPayments().getForCommitment(commitmentId)
    val allocated = db.financialCommitmentPaymentAllocations().getForCommitment(commitmentId)
    val paid = individual.sumOf { it.amountMinor } + allocated.sumOf { it.amountMinor }
    val stamps = buildList {
        individual.forEach { add(CommitmentSettlementStamp(it.dateValue, it.accountId, it.transactionId, it.createdAt)) }
        allocated.forEach { allocation ->
            db.financialCommitmentBatchPayments().get(allocation.paymentId)?.let { batch ->
                add(CommitmentSettlementStamp(batch.dateValue, batch.accountId, batch.transactionId, batch.createdAt))
            }
        }
    }
    val latest = stamps.maxWithOrNull(compareBy<CommitmentSettlementStamp> { it.dateValue }.thenBy { it.createdAt })
    val today = financeTodayDate()
    val candidateSettlementDate = latest?.dateValue?.takeIf { it.isNotBlank() }
        ?: row.settledAt.takeIf { it.isNotBlank() } ?: today
    val wasSettled = row.status == "done"
    val totalDueAtPaymentDate = installmentTotalDueMinor(row, candidateSettlementDate, includeSettled = true)
    val settledAtPaymentDate = paid >= totalDueAtPaymentDate
    val totalDueNow = if (wasSettled && !settledAtPaymentDate)
        installmentTotalDueMinor(row, today, includeSettled = true) else totalDueAtPaymentDate
    val fullyPaid = settledAtPaymentDate || (wasSettled && paid >= totalDueNow)
    db.financialCommitments().upsert(row.copy(
        status = if (fullyPaid) "done" else "open",
        settledAt = if (fullyPaid) candidateSettlementDate else "",
        settlementAccountId = if (fullyPaid) latest?.accountId.orEmpty() else "",
        transactionId = if (fullyPaid) latest?.transactionId.orEmpty() else ""
    ))
}
