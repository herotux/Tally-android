package app.chobkhat.data.local

import androidx.room.withTransaction
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.core.date.financeTodayDate
import app.chobkhat.core.date.financeLatinDigits
import java.util.UUID
import org.json.JSONObject

/** Rebalances only unpaid balances; settled rows and their payment history remain untouched. */
suspend fun rescheduleInstallmentPlan(
    db: ChobKhatDatabase,
    planRows: List<FinancialCommitmentEntity>,
    newTotalCount: Int,
    dueDateForPeriod: (firstDate: String, periodIndex: Int, intervalDays: Int) -> String,
    newFirstDueDate: String? = null
) {
    db.withTransaction {
        require(newTotalCount in 1..360) { "تعداد اقساط باید بین ۱ تا ۳۶۰ باشد." }
        val currentRows = planRows.mapNotNull { db.financialCommitments().get(it.id) }
            .filter { it.status == "open" || it.status == "done" }
            .sortedBy { it.part }
        require(currentRows.isNotEmpty()) { "برنامه اقساط پیدا نشد." }
        require(newTotalCount != currentRows.size) { "تعداد جدید با تعداد فعلی یکسان است." }
        val completedRows = currentRows.filter { it.status == "done" }
        require(completedRows.all { it.part <= newTotalCount }) {
            "تعداد جدید نمی‌تواند از شماره بالاترین قسط تسویه‌شده کمتر باشد."
        }
        val openRows = currentRows.filter { it.status == "open" }
        val today = financeTodayDate()
        require(openRows.none { installmentLateFeeForRow(it, today) > 0L }) {
            "ابتدا جریمه دیرکرد اقساط معوق را تسویه کن؛ سپس می‌توانی برنامه را بازقسط‌بندی کنی."
        }
        val paidById = openRows.associate { row ->
            val individual = db.financialCommitmentPayments().getForCommitment(row.id).sumOf { it.amountMinor }
            val allocated = db.financialCommitmentPaymentAllocations().getForCommitment(row.id).sumOf { it.amountMinor }
            row.id to Math.addExact(individual, allocated)
        }
        val partiallyPaidRows = openRows.filter { (paidById[it.id] ?: 0L) > 0L }
        val newOpenCount = newTotalCount - completedRows.size
        require(newOpenCount >= partiallyPaidRows.size) {
            "تعداد جدید نمی‌تواند از تعداد اقساط تسویه‌شده و دارای پرداخت ناقص کمتر باشد."
        }
        val remainingTotal = openRows.fold(0L) { total, row ->
            Math.addExact(total, (row.amountMinor - (paidById[row.id] ?: 0L)).coerceAtLeast(0L))
        }
        require(newOpenCount == 0 || remainingTotal >= newOpenCount.toLong()) {
            "مانده اقساط برای این تعداد قسط کافی نیست."
        }
        require(newOpenCount > 0 || remainingTotal == 0L) {
            "برای مانده بدهی، حداقل یک قسط باز لازم است."
        }

        val unpaidRows = openRows.filter { (paidById[it.id] ?: 0L) == 0L }
            .sortedWith(compareBy<FinancialCommitmentEntity> { it.dueDate }.thenBy { it.part })
        val keptRows = (partiallyPaidRows.sortedBy { it.part } +
            unpaidRows.take((newOpenCount - partiallyPaidRows.size).coerceAtLeast(0)))
        val removedRows = openRows.filter { row -> keptRows.none { it.id == row.id } }
        removedRows.forEach { row ->
            require(db.financialCommitmentPayments().getForCommitment(row.id).isEmpty() &&
                db.financialCommitmentPaymentAllocations().getForCommitment(row.id).isEmpty()) {
                "قسطی که پرداخت دارد قابل حذف نیست."
            }
        }

        val usedParts = completedRows.map { it.part }.toSet()
        val openParts = (1..newTotalCount).filterNot { it in usedParts }
        require(openParts.size == newOpenCount)
        val shares = distributeRemainingInstallmentBalance(remainingTotal, newOpenCount)
        val template = openRows.firstOrNull() ?: currentRows.first()
        val planGroupId = template.groupId.ifBlank { UUID.randomUUID().toString() }
        val earliestDue = openRows.minByOrNull { it.dueDate }?.dueDate ?: template.dueDate
        val firstDue = newFirstDueDate?.takeIf { it.isNotBlank() } ?: if ((financeDateMillis(earliestDue) ?: Long.MIN_VALUE) <
            (financeDateMillis(today) ?: Long.MAX_VALUE)) today else earliestDue
        require(financeDateMillis(firstDue) != null && firstDue.financeLatinDigits() >= today.financeLatinDigits()) {
            "تاریخ اولین قسط جدید معتبر نیست یا در گذشته قرار دارد."
        }
        val intervalDays = JSONObject(template.payloadJson).optInt("frequencyDays", 0).coerceAtLeast(0)
        val partialPaidTotal = partiallyPaidRows.fold(0L) { total, row ->
            Math.addExact(total, paidById[row.id] ?: 0L)
        }
        val scheduledPayable = Math.addExact(
            Math.addExact(completedRows.fold(0L) { total, row -> Math.addExact(total, row.amountMinor) }, partialPaidTotal),
            remainingTotal
        )
        val advanceMinor = db.financialCommitmentPlanAdvances().get(planGroupId)?.amountMinor
            ?: JSONObject(template.payloadJson).optLong("downPaymentMinor", 0L)
        val templatePayload = JSONObject(template.payloadJson)
        val originalContractAmount = templatePayload.optLong(
            "contractAmount", Math.addExact(scheduledPayable, advanceMinor)
        )
        val originalFinancedPrincipal = templatePayload.optLong(
            "financedPrincipalMinor", (originalContractAmount - advanceMinor).coerceAtLeast(0L)
        )
        val newTotalPayable = Math.addExact(scheduledPayable, advanceMinor)

        val updatedOpenRows = (0 until newOpenCount).map { index ->
            val existing = keptRows.getOrNull(index)
            val paid = existing?.let { paidById[it.id] ?: 0L } ?: 0L
            val newAmount = Math.addExact(paid, shares[index])
            val newDue = dueDateForPeriod(firstDue, index, intervalDays)
            val part = openParts[index]
            val payload = JSONObject(existing?.payloadJson ?: template.payloadJson)
                .put("schedulePattern", "equal")
                .put("interestMode", "none")
                .put("interestRateBasisPoints", 0)
                .put("principalMinor", newAmount)
                .put("interestMinor", 0L)
                .put("amount", newAmount)
                .put("contractAmount", originalContractAmount)
                .put("totalPayable", newTotalPayable)
                .put("downPaymentMinor", advanceMinor)
                .put("financedPrincipalMinor", originalFinancedPrincipal)
                .put("frequencyDays", intervalDays)
                .put("due", newDue)
            if (existing != null) {
                existing.copy(
                    amountMinor = newAmount,
                    dueDate = newDue,
                    part = part,
                    parts = newTotalCount,
                    groupId = planGroupId,
                    payloadJson = payload.toString()
                )
            } else {
                FinancialCommitmentEntity(
                    id = UUID.randomUUID().toString(),
                    kind = "installment",
                    direction = template.direction,
                    title = template.title,
                    person = template.person,
                    amountMinor = newAmount,
                    currencyCode = template.currencyCode,
                    dueDate = newDue,
                    groupId = planGroupId,
                    part = part,
                    parts = newTotalCount,
                    note = template.note,
                    payloadJson = payload.toString()
                )
            }
        }

        require(updatedOpenRows.zipWithNext().all { (first, next) -> next.dueDate > first.dueDate }) {
            "پس از اعمال تعطیلات، تاریخ اقساط جدید تکراری یا نامرتب شده است."
        }

        db.financialCommitments().upsertAll(
            completedRows.map { it.copy(parts = newTotalCount, groupId = planGroupId) } + updatedOpenRows
        )
        removedRows.forEach { db.financialCommitments().delete(it.id) }

        // Any previously unapplied batch-payment credit is automatically applied to the new open schedule.
        val existingBatchIds = currentRows.flatMap { row ->
            db.financialCommitmentPaymentAllocations().getForCommitment(row.id)
        }.map { it.paymentId }.distinct()
        existingBatchIds.forEach { paymentId ->
            val batch = db.financialCommitmentBatchPayments().get(paymentId) ?: return@forEach
            val allocatedSoFar = db.financialCommitmentPaymentAllocations().getForPayment(paymentId)
                .sumOf { it.amountMinor }
            val credit = (batch.amountMinor - allocatedSoFar).coerceAtLeast(0L)
            if (credit > 0L) {
                val targets = updatedOpenRows.mapNotNull { db.financialCommitments().get(it.id) }.map { row ->
                    val individualPaid = db.financialCommitmentPayments().getForCommitment(row.id).sumOf { it.amountMinor }
                    val batchPaid = db.financialCommitmentPaymentAllocations().getForCommitment(row.id).sumOf { it.amountMinor }
                    InstallmentPaymentTarget(
                        row.id, row.part, row.dueDate,
                        (row.amountMinor - individualPaid - batchPaid).coerceAtLeast(0L)
                    )
                }
                val creditAllocation = allocateInstallmentPayment(
                    credit, targets, InstallmentPaymentAllocationPolicy.OLDEST_DUE_FIRST
                )
                if (creditAllocation.allocations.isNotEmpty()) {
                    db.financialCommitmentPaymentAllocations().upsertAll(
                        creditAllocation.allocations.map { allocation ->
                            FinancialCommitmentPaymentAllocationEntity(
                                UUID.randomUUID().toString(), paymentId, allocation.commitmentId, allocation.amountMinor
                            )
                        }
                    )
                    creditAllocation.allocations.map { it.commitmentId }.distinct()
                        .forEach { refreshInstallmentSettlement(db, it) }
                }
            }
        }
    }
}
