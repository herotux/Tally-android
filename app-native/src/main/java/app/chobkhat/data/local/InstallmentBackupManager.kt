package app.chobkhat.data.local

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

data class InstallmentBackupReport(
    val plans: Int,
    val installments: Int,
    val individualPayments: Int,
    val batchPayments: Int,
    val allocations: Int,
    val advances: Int,
    val transactions: Int,
    val accounts: Int
)

object InstallmentBackupManager {
    private const val FORMAT = "chobkhat-installments"
    private const val VERSION = 1

    suspend fun export(db: ChobKhatDatabase): String {
        val commitments = db.financialCommitments().getAllInstallments()
        val payments = db.financialCommitmentPayments().getAll()
        val batchPayments = db.financialCommitmentBatchPayments().getAll()
        val allocations = db.financialCommitmentPaymentAllocations().getAll()
        val advances = db.financialCommitmentPlanAdvances().getAll()
        val transactionIds = buildSet {
            payments.mapNotNullTo(this) { it.transactionId.takeIf(String::isNotBlank) }
            batchPayments.mapNotNullTo(this) { it.transactionId.takeIf(String::isNotBlank) }
            advances.mapNotNullTo(this) { it.transactionId.takeIf(String::isNotBlank) }
        }
        val transactions = transactionIds.mapNotNull { db.transactions().get(it) }
        require(transactions.map { it.id }.toSet() == transactionIds) {
            "یکی از تراکنش‌های مرتبط با اقساط در دفتر حساب پیدا نشد؛ پشتیبان کامل ساخته نشد."
        }
        val accountIds = (payments.map { it.accountId } + batchPayments.map { it.accountId } +
            advances.map { it.accountId } + transactions.map { it.accountId }).toSet()
        val accounts = accountIds.mapNotNull { db.accounts().get(it) }
        require(accounts.map { it.id }.toSet() == accountIds) { "یکی از حساب‌های مرتبط با اقساط پیدا نشد؛ پشتیبان کامل ساخته نشد." }
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("createdAt", System.currentTimeMillis())
            .put("accounts", JSONArray().apply {
                accounts.forEach { account ->
                    put(JSONObject().put("id", account.id).put("name", account.name)
                        .put("balanceMinor", account.balanceMinor).put("currencyCode", account.currencyCode)
                        .put("archived", account.archived).put("payloadJson", account.payloadJson))
                }
            })
            .put("commitments", JSONArray().apply {
                commitments.forEach { row ->
                    put(JSONObject()
                        .put("id", row.id).put("kind", row.kind).put("direction", row.direction)
                        .put("title", row.title).put("person", row.person).put("amountMinor", row.amountMinor)
                        .put("currencyCode", row.currencyCode).put("dueDate", row.dueDate).put("status", row.status)
                        .put("groupId", row.groupId).put("part", row.part).put("parts", row.parts)
                        .put("note", row.note).put("settlementAccountId", row.settlementAccountId)
                        .put("settledAt", row.settledAt).put("transactionId", row.transactionId)
                        .put("payloadJson", row.payloadJson).put("createdAt", row.createdAt))
                }
            })
            .put("payments", JSONArray().apply {
                payments.forEach { row ->
                    put(JSONObject().put("id", row.id).put("commitmentId", row.commitmentId)
                        .put("amountMinor", row.amountMinor).put("accountId", row.accountId)
                        .put("dateValue", row.dateValue).put("note", row.note)
                        .put("transactionId", row.transactionId).put("createdAt", row.createdAt))
                }
            })
            .put("batchPayments", JSONArray().apply {
                batchPayments.forEach { row ->
                    put(JSONObject().put("id", row.id).put("amountMinor", row.amountMinor)
                        .put("accountId", row.accountId).put("dateValue", row.dateValue)
                        .put("note", row.note).put("transactionId", row.transactionId)
                        .put("createdAt", row.createdAt))
                }
            })
            .put("allocations", JSONArray().apply {
                allocations.forEach { row ->
                    put(JSONObject().put("id", row.id).put("paymentId", row.paymentId)
                        .put("commitmentId", row.commitmentId).put("amountMinor", row.amountMinor))
                }
            })
            .put("advances", JSONArray().apply {
                advances.forEach { row ->
                    put(JSONObject().put("groupId", row.groupId).put("amountMinor", row.amountMinor)
                        .put("accountId", row.accountId).put("dateValue", row.dateValue)
                        .put("transactionId", row.transactionId).put("createdAt", row.createdAt))
                }
            })
            .put("transactions", JSONArray().apply {
                transactions.forEach { row ->
                    put(JSONObject().put("id", row.id).put("accountId", row.accountId)
                        .put("title", row.title).put("amountMinor", row.amountMinor)
                        .put("occurredAtEpochMillis", row.occurredAtEpochMillis)
                        .put("kind", row.kind).put("payloadJson", row.payloadJson))
                }
            })
        return root.toString(2)
    }

    fun inspect(json: String): InstallmentBackupReport {
        val root = JSONObject(json.removePrefix("\uFEFF"))
        require(root.optString("format") == FORMAT) { "این فایل، پشتیبان اقساط چوب‌خط نیست." }
        require(root.optInt("version") in 1..VERSION) { "نسخه پشتیبان اقساط پشتیبانی نمی‌شود." }
        val commitments = root.optJSONArray("commitments") ?: JSONArray()
        val payments = root.optJSONArray("payments") ?: JSONArray()
        val batch = root.optJSONArray("batchPayments") ?: JSONArray()
        val allocations = root.optJSONArray("allocations") ?: JSONArray()
        val advances = root.optJSONArray("advances") ?: JSONArray()
        val transactions = root.optJSONArray("transactions") ?: JSONArray()
        val accounts = root.optJSONArray("accounts") ?: JSONArray()
        return InstallmentBackupReport(
            plans = commitments.toObjects().map { it.optString("groupId") }.filter { it.isNotBlank() }.distinct().size,
            installments = commitments.length(),
            individualPayments = payments.length(),
            batchPayments = batch.length(),
            allocations = allocations.length(),
            advances = advances.length(),
            transactions = transactions.length(),
            accounts = accounts.length()
        )
    }

    suspend fun restore(db: ChobKhatDatabase, json: String): InstallmentBackupReport {
        val clean = json.removePrefix("\uFEFF")
        val report = inspect(clean)
        val root = JSONObject(clean)
        val commitments = (root.optJSONArray("commitments") ?: JSONArray()).toObjects().map { item ->
            FinancialCommitmentEntity(
                id = item.requiredString("id"),
                kind = "installment",
                direction = item.optString("direction", "pay"),
                title = item.optString("title"),
                person = item.optString("person"),
                amountMinor = item.getLong("amountMinor"),
                currencyCode = item.optString("currencyCode", "IRR"),
                dueDate = item.optString("dueDate"),
                status = item.optString("status", "open"),
                groupId = item.optString("groupId"),
                part = item.optInt("part"),
                parts = item.optInt("parts"),
                note = item.optString("note"),
                settlementAccountId = item.optString("settlementAccountId"),
                settledAt = item.optString("settledAt"),
                transactionId = item.optString("transactionId"),
                payloadJson = item.optString("payloadJson", "{}"),
                createdAt = item.optLong("createdAt", System.currentTimeMillis())
            ).also { require(it.id.isNotBlank() && it.amountMinor > 0L) { "یکی از اقساط در پشتیبان معتبر نیست." } }
        }
        val payments = (root.optJSONArray("payments") ?: JSONArray()).toObjects().map { item ->
            FinancialCommitmentPaymentEntity(
                id = item.requiredString("id"),
                commitmentId = item.requiredString("commitmentId"),
                amountMinor = item.getLong("amountMinor"),
                accountId = item.requiredString("accountId"),
                dateValue = item.requiredString("dateValue"),
                note = item.optString("note"),
                transactionId = item.optString("transactionId"),
                createdAt = item.optLong("createdAt", System.currentTimeMillis())
            ).also { require(it.amountMinor > 0L) { "مبلغ یکی از پرداخت‌ها معتبر نیست." } }
        }
        val batchPayments = (root.optJSONArray("batchPayments") ?: JSONArray()).toObjects().map { item ->
            FinancialCommitmentBatchPaymentEntity(
                id = item.requiredString("id"),
                amountMinor = item.getLong("amountMinor"),
                accountId = item.requiredString("accountId"),
                dateValue = item.requiredString("dateValue"),
                note = item.optString("note"),
                transactionId = item.optString("transactionId"),
                createdAt = item.optLong("createdAt", System.currentTimeMillis())
            ).also { require(it.amountMinor > 0L) { "مبلغ یکی از پرداخت‌های چندقسطی معتبر نیست." } }
        }
        val allocations = (root.optJSONArray("allocations") ?: JSONArray()).toObjects().map { item ->
            FinancialCommitmentPaymentAllocationEntity(
                id = item.requiredString("id"),
                paymentId = item.requiredString("paymentId"),
                commitmentId = item.requiredString("commitmentId"),
                amountMinor = item.getLong("amountMinor")
            ).also { require(it.amountMinor > 0L) { "مبلغ تخصیص یکی از پرداخت‌ها معتبر نیست." } }
        }
        val advances = (root.optJSONArray("advances") ?: JSONArray()).toObjects().map { item ->
            FinancialCommitmentPlanAdvanceEntity(
                groupId = item.requiredString("groupId"),
                amountMinor = item.getLong("amountMinor"),
                accountId = item.requiredString("accountId"),
                dateValue = item.requiredString("dateValue"),
                transactionId = item.requiredString("transactionId"),
                createdAt = item.optLong("createdAt", System.currentTimeMillis())
            ).also { require(it.amountMinor > 0L) { "مبلغ یکی از پیش‌پرداخت‌ها معتبر نیست." } }
        }
        val accounts = (root.optJSONArray("accounts") ?: JSONArray()).toObjects().map { item ->
            AccountEntity(
                id = item.requiredString("id"),
                name = item.optString("name", "حساب بازیابی‌شده"),
                balanceMinor = item.optLong("balanceMinor", 0L),
                currencyCode = item.optString("currencyCode", "IRR"),
                archived = item.optBoolean("archived", false),
                payloadJson = item.optString("payloadJson", "{}")
            )
        }
        val transactions = (root.optJSONArray("transactions") ?: JSONArray()).toObjects().map { item ->
            TransactionEntity(
                id = item.requiredString("id"),
                accountId = item.requiredString("accountId"),
                title = item.optString("title"),
                amountMinor = item.getLong("amountMinor"),
                occurredAtEpochMillis = item.getLong("occurredAtEpochMillis"),
                kind = item.optString("kind"),
                payloadJson = item.optString("payloadJson", "{}")
            )
        }

        val commitmentIds = commitments.map { it.id }.toSet()
        require(payments.all { it.commitmentId in commitmentIds }) { "پرداختی به قسطی خارج از این پشتیبان متصل است." }
        require(allocations.all { it.commitmentId in commitmentIds && batchPayments.any { batch -> batch.id == it.paymentId } }) {
            "تخصیص یکی از پرداخت‌های چندقسطی ناقص است."
        }
        val batchById = batchPayments.associateBy { it.id }
        require(allocations.groupBy { it.paymentId }.all { (paymentId, rows) ->
            rows.sumOf { it.amountMinor } <= (batchById[paymentId]?.amountMinor ?: 0L)
        }) { "جمع تخصیص‌های یک پرداخت چندقسطی از مبلغ همان پرداخت بیشتر است." }
        val accountIds = (payments.map { it.accountId } + batchPayments.map { it.accountId } + advances.map { it.accountId } +
            transactions.map { it.accountId }).toSet()
        val backupAccounts = accounts.associateBy { it.id }
        require(accountIds.all { id -> id in backupAccounts || db.accounts().get(id) != null }) {
            "یکی از حساب‌های مرتبط با این پشتیبان وجود ندارد."
        }
        accounts.forEach { saved ->
            val existing = db.accounts().get(saved.id)
            require(existing == null || existing.currencyCode == saved.currencyCode) {
                "واحد پول حساب موجود با نسخه پشتیبان متفاوت است: ${saved.name}"
            }
        }
        payments.forEach { saved ->
            val existing = db.financialCommitmentPayments().get(saved.id)
            require(existing == null || existing == saved) {
                "پرداختی با شناسه یکسان اما اطلاعات متفاوت در برنامه وجود دارد: ${saved.id}"
            }
        }
        batchPayments.forEach { saved ->
            val existing = db.financialCommitmentBatchPayments().get(saved.id)
            require(existing == null || existing == saved) {
                "پرداخت چندقسطی با شناسه یکسان اما اطلاعات متفاوت در برنامه وجود دارد: ${saved.id}"
            }
        }
        advances.forEach { saved ->
            val existing = db.financialCommitmentPlanAdvances().get(saved.groupId)
            require(existing == null || existing == saved) {
                "پیش‌پرداخت برنامه با شناسه یکسان اما اطلاعات متفاوت در برنامه وجود دارد: ${saved.groupId}"
            }
        }
        val transactionById = transactions.associateBy { it.id }
        val referencedTransactionIds = (payments.map { it.transactionId } + batchPayments.map { it.transactionId } +
            advances.map { it.transactionId }).filter { it.isNotBlank() }.toSet()
        require(referencedTransactionIds.all { it in transactionById }) {
            "بخشی از تراکنش‌های پرداخت در فایل پشتیبان وجود ندارد."
        }

        db.withTransaction {
            accounts.forEach { saved ->
                if (db.accounts().get(saved.id) == null) db.accounts().upsert(saved)
            }
            transactions.forEach { saved ->
                val existing = db.transactions().get(saved.id)
                if (existing == null) {
                    db.transactions().upsert(saved)
                } else {
                    require(existing.accountId == saved.accountId && existing.amountMinor == saved.amountMinor &&
                        existing.kind == saved.kind && existing.occurredAtEpochMillis == saved.occurredAtEpochMillis) {
                        "تراکنشی با شناسه تکراری اما اطلاعات متفاوت پیدا شد: ${saved.id}"
                    }
                }
            }
            db.financialCommitments().upsertAll(commitments)
            payments.forEach { db.financialCommitmentPayments().upsert(it) }
            batchPayments.forEach { batch ->
                db.financialCommitmentPaymentAllocations().deleteForPayment(batch.id)
                db.financialCommitmentBatchPayments().upsert(batch)
            }
            db.financialCommitmentPaymentAllocations().upsertAll(allocations)
            advances.forEach { db.financialCommitmentPlanAdvances().upsert(it) }
        }
        return report
    }

    private fun JSONArray.toObjects(): List<JSONObject> =
        (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.requiredString(key: String): String =
        optString(key).takeIf { it.isNotBlank() } ?: error("فیلد «$key» در پشتیبان وجود ندارد.")
}
