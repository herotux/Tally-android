package app.chobkhat.data.local

import app.chobkhat.core.date.normalizeFinanceDate

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class TallyRestoreReport(
    val accounts: Int,
    val transactions: Int,
    val categories: Int,
    val loans: Int,
    val assets: Int,
    val commitments: Int,
    val financialGoals: Int,
    val goalMoves: Int,
    val tasks: Int,
    val habits: Int,
    val events: Int,
    val customTypes: Int,
    val settingsKeys: Int,
    val formatVersion: Int
)

object TallyBackupImporter {
    fun inspect(json: String): TallyRestoreReport {
        val root = JSONObject(json.removePrefix("\uFEFF"))
        require(root.has("accounts") && root.has("txns")) { "این فایل پشتیبان تالی نیست." }
        val accounts = root.optJSONArray("accounts") ?: JSONArray()
        val txns = root.optJSONArray("txns") ?: JSONArray()
        return TallyRestoreReport(
            accounts = accounts.length(),
            transactions = txns.length(),
            categories = root.optJSONArray("cats")?.length() ?: 0,
            loans = root.optJSONArray("loans")?.length() ?: 0,
            assets = root.optJSONArray("assets")?.length() ?: 0,
            commitments = root.optJSONArray("commitments")?.length() ?: 0,
            financialGoals = root.optJSONArray("financialGoals")?.length() ?: 0,
            goalMoves = root.optJSONArray("goalMoves")?.length() ?: 0,
            tasks = root.optJSONArray("tasks")?.length() ?: 0,
            habits = root.optJSONArray("habits")?.length() ?: 0,
            events = root.optJSONArray("events")?.length() ?: 0,
            customTypes = root.optJSONArray("types")?.length() ?: 0,
            settingsKeys = root.optJSONObject("settings")?.length() ?: 0,
            formatVersion = root.optInt("v", 1)
        )
    }

    suspend fun restore(db: ChobKhatDatabase, json: String): TallyRestoreReport {
        val cleanJson = json.removePrefix("\uFEFF")
        val root = JSONObject(cleanJson)
        val report = inspect(cleanJson)
        val accountArray = root.optJSONArray("accounts") ?: JSONArray()
        val txnArray = root.optJSONArray("txns") ?: JSONArray()

        // The first occurrence keeps its Tally id, matching migrate() in the original app.
        // Later duplicate account rows get unique local ids but references continue to target
        // the first row, as they do in the original notebook's id lookup.
        val usedAccountIds = mutableSetOf<String>()
        val accountIdMap = linkedMapOf<String, String>()
        val accountRows = mutableListOf<Pair<AccountEntity, Long>>()
        for (i in 0 until accountArray.length()) {
            val item = accountArray.optJSONObject(i) ?: continue
            val originalId = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val localId = uniqueId(originalId, usedAccountIds)
            accountIdMap.putIfAbsent(originalId, localId)
            val opening = decimal(item.opt("opening"))?.longExactOrNull() ?: 0L
            accountRows += AccountEntity(
                id = localId,
                name = item.optString("name").ifBlank { "حساب واردشده" },
                balanceMinor = opening,
                currencyCode = item.optString("currency").uppercase(Locale.ROOT).ifBlank { "IRR" },
                archived = item.optBoolean("archived", false),
                payloadJson = item.toString()
            ) to opening
        }

        val openingBalances = accountRows.associate { it.first.id to it.second }
        val movements = mutableListOf<TallyBalanceMovement>()
        val usedTransactionIds = mutableSetOf<String>()
        val transactions = mutableListOf<TransactionEntity>()
        for (i in 0 until txnArray.length()) {
            val item = txnArray.optJSONObject(i) ?: continue
            val originalId = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val accountId = accountIdMap[item.optString("account")] ?: continue
            val amount = decimal(item.opt("amount"))?.longExactOrNull() ?: continue
            val timestamp = item.optLong("ts", 0L).takeIf { it > 0L }
                ?: parseDate(item.optString("date")) ?: continue
            val kind = item.optString("type").lowercase(Locale.ROOT)
            val title = item.optString("note").ifBlank {
                item.optString("cat").ifBlank { item.optString("type").ifBlank { "تراکنش واردشده" } }
            }
            val transactionPayload = JSONObject(item.toString())
            if (kind == "transfer") {
                accountIdMap[item.optString("to")]?.let { transactionPayload.put("destinationAccountId", it) }
            }
            transactions += TransactionEntity(
                id = uniqueId(originalId, usedTransactionIds),
                accountId = accountId,
                title = title,
                amountMinor = amount,
                occurredAtEpochMillis = timestamp,
                kind = kind,
                payloadJson = transactionPayload.toString()
            )

            movements += TallyBalanceMovement(
                accountId = accountId,
                kind = kind,
                amount = amount,
                direction = item.optString("dir"),
                destinationAccountId = accountIdMap[item.optString("to")],
                destinationAmount = decimal(item.opt("toAmount"))?.longExactOrNull()
            )
        }
        val balances = TallyBalanceCalculator.calculate(openingBalances, movements)
        val accounts = accountRows.map { (account, _) ->
            account.copy(balanceMinor = balances[account.id] ?: account.balanceMinor)
        }

        val rawRecords = mutableListOf<TallyBackupRecordEntity>()
        val operationalRecords = mutableListOf<TallyOperationalRecordEntity>()
        val usedRecordIds = mutableMapOf<String, MutableSet<String>>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val collection = keys.next()
            val value = root.opt(collection) ?: continue
            when (value) {
                is JSONArray -> for (i in 0 until value.length()) {
                    val row = value.opt(i) ?: continue
                    val obj = row as? JSONObject
                    val originalId = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: i.toString()
                    val recordId = uniqueId(originalId, usedRecordIds.getOrPut(collection) { mutableSetOf() })
                    val payload = row.toString()
                    rawRecords += TallyBackupRecordEntity(collection, recordId, payload)
                    if (obj != null && collection !in setOf("accounts", "txns")) {
                        operationalRecords += obj.toOperationalRecord(collection, recordId, payload)
                    }
                }
                is JSONObject -> {
                    val recordId = uniqueId(collection, usedRecordIds.getOrPut(collection) { mutableSetOf() })
                    rawRecords += TallyBackupRecordEntity(collection, recordId, value.toString())
                    if (collection == "settings") {
                        operationalRecords += TallyOperationalRecordEntity(
                            collectionName = collection,
                            recordId = recordId,
                            title = "تنظیمات",
                            kind = "",
                            status = "",
                            amount = null,
                            dateValue = "",
                            accountId = "",
                            person = "",
                            groupId = "",
                            part = null,
                            parts = null,
                            direction = "",
                            currency = "",
                            payloadJson = value.toString()
                        )
                    }
                }
            }
        }

        // Build typed financial projections alongside the untouched raw Tally rows.
        val assetRows = mutableListOf<FinancialAssetEntity>()
        val assetArray = root.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assetArray.length()) {
            val item = assetArray.optJSONObject(i) ?: continue
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            assetRows += FinancialAssetEntity(
                id = id,
                name = item.optString("name").ifBlank { "دارایی" },
                valueMinor = decimal(item.opt("value"))?.longExactOrNull() ?: 0L,
                currencyCode = item.optString("currency").ifBlank { "IRR" },
                icon = item.optString("i").ifBlank { "diamond" },
                emoji = item.optString("e"),
                color = item.optString("c").ifBlank { "#A646C9" },
                note = item.optString("note"),
                payloadJson = item.toString()
            )
        }

        val loanRows = mutableListOf<FinancialLoanEntity>()
        val loanIds = mutableSetOf<String>()
        val loanArray = root.optJSONArray("loans") ?: JSONArray()
        for (i in 0 until loanArray.length()) {
            val item = loanArray.optJSONObject(i) ?: continue
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            if (!loanIds.add(id)) continue
            val accountId = accountIdMap[item.optString("account")].orEmpty()
            val accountCurrency = accounts.firstOrNull { it.id == accountId }?.currencyCode ?: "IRR"
            loanRows += FinancialLoanEntity(
                id = id,
                kind = item.optString("kind").ifBlank { "lend" },
                person = item.optString("person"),
                accountId = accountId,
                currencyCode = accountCurrency,
                dateValue = normalizeFinanceDate(item.optString("date")).ifBlank { item.optString("date") },
                note = item.optString("note"),
                status = item.optString("status").ifBlank { "open" },
                payloadJson = item.toString(),
                createdAt = item.optLong("ts", System.currentTimeMillis())
            )
        }

        val loanEntryRows = mutableListOf<FinancialLoanEntryEntity>()
        for (i in 0 until txnArray.length()) {
            val item = txnArray.optJSONObject(i) ?: continue
            if (item.optString("type") != "loan") continue
            val loanId = item.optString("loan")
            if (loanId.isBlank() || loanId !in loanIds) continue
            val amount = decimal(item.opt("amount"))?.longExactOrNull() ?: continue
            val accountId = accountIdMap[item.optString("account")].orEmpty()
            loanEntryRows += FinancialLoanEntryEntity(
                id = item.optString("id").ifBlank { "loan-entry-$i" },
                loanId = loanId,
                entryKind = if (item.optBoolean("principal", false)) "draw" else "payment",
                amountMinor = amount,
                accountId = accountId,
                dateValue = normalizeFinanceDate(item.optString("date")).ifBlank { item.optString("date") },
                dueDate = normalizeFinanceDate(item.optString("due")).ifBlank { item.optString("due") },
                feeMinor = decimal(item.opt("fee"))?.longExactOrNull() ?: 0L,
                extraMinor = decimal(item.opt("onTop"))?.longExactOrNull() ?: 0L,
                note = item.optString("note"),
                payloadJson = item.toString(),
                createdAt = item.optLong("ts", System.currentTimeMillis())
            )
        }

        val commitmentRows = mutableListOf<FinancialCommitmentEntity>()
        val commitmentArray = root.optJSONArray("commitments") ?: JSONArray()
        val usedCommitmentIds = mutableSetOf<String>()
        for (i in 0 until commitmentArray.length()) {
            val item = commitmentArray.optJSONObject(i) ?: continue
            val originalId = item.optString("id").takeIf { it.isNotBlank() } ?: "commitment-$i"
            val id = uniqueId(originalId, usedCommitmentIds)
            val amount = decimal(item.opt("amount"))?.longExactOrNull() ?: continue
            val kind = item.optString("kind").ifBlank { "installment" }
            if (kind !in setOf("installment", "check")) continue
            val direction = item.optString("direction").ifBlank { "pay" }
            if (direction !in setOf("pay", "receive")) continue
            commitmentRows += FinancialCommitmentEntity(
                id = id,
                kind = kind,
                direction = direction,
                title = item.optString("title").ifBlank { if (kind == "check") "چک واردشده" else "قسط واردشده" },
                person = item.optString("person"),
                amountMinor = amount,
                currencyCode = item.optString("currency").ifBlank { "IRR" },
                dueDate = normalizeFinanceDate(item.optString("due")).ifBlank { item.optString("due") },
                status = item.optString("status").ifBlank { "open" },
                checkNumber = item.optString("checkNo"),
                bankName = item.optString("bank"),
                groupId = item.optString("groupId"),
                part = item.optInt("part", 0),
                parts = item.optInt("parts", 0),
                note = item.optString("note"),
                settlementAccountId = transactions.firstOrNull { it.id == item.optString("txnId") }?.accountId.orEmpty(),
                settledAt = normalizeFinanceDate(item.optString("settledDate")).ifBlank { item.optString("settledDate") },
                transactionId = item.optString("txnId"),
                payloadJson = item.toString(),
                createdAt = item.optLong("ts", System.currentTimeMillis())
            )
        }

        val commitmentPaymentRows = commitmentRows.mapNotNull { item ->
            if (item.kind != "installment" || item.status != "done" || item.transactionId.isBlank() ||
                item.settlementAccountId.isBlank() || item.settledAt.isBlank()) return@mapNotNull null
            FinancialCommitmentPaymentEntity(
                id = "legacy-import-${item.id}",
                commitmentId = item.id,
                amountMinor = item.amountMinor,
                accountId = item.settlementAccountId,
                dateValue = item.settledAt,
                transactionId = item.transactionId
            )
        }

        // Validate and build everything before the transaction. Any failure inside the transaction
        // rolls back the previous notebook rather than leaving a half-restored database.
        db.withTransaction {
            db.accounts().deleteAll()
            db.transactions().deleteAll()
            db.accountSmsSenders().deleteAll()
            db.smsInbox().deleteAll()
            db.tallyBackup().clearRecords()
            db.tallyBackup().clearOperationalRecords()
            db.accounts().insertAll(accounts)
            db.transactions().insertAll(transactions)
            db.tallyBackup().saveRecords(rawRecords)
            db.tallyBackup().saveOperationalRecords(operationalRecords)
            db.financialAssets().deleteAll()
            db.financialLoans().deleteAll()
            db.financialLoanEntries().deleteAll()
            assetRows.forEach { db.financialAssets().upsert(it) }
            loanRows.forEach { db.financialLoans().upsert(it) }
            db.financialLoanEntries().insertAll(loanEntryRows)
            db.financialCommitmentPaymentAllocations().deleteAll()
            db.financialCommitmentBatchPayments().deleteAll()
            db.financialCommitmentPlanAdvances().deleteAll()
            db.financialCommitments().deleteAll()
            db.financialCommitmentPayments().deleteAll()
            db.financialCommitments().upsertAll(commitmentRows)
            commitmentPaymentRows.forEach { db.financialCommitmentPayments().upsert(it) }
            db.tallyBackup().saveArchive(
                TallyBackupArchiveEntity(
                    rawJson = cleanJson,
                    formatVersion = report.formatVersion,
                    importedAt = System.currentTimeMillis(),
                    accountCount = report.accounts,
                    transactionCount = report.transactions,
                    loanCount = report.loans,
                    assetCount = report.assets
                )
            )
        }
        return report.copy(accounts = accounts.size, transactions = transactions.size)
    }

    private fun JSONObject.toOperationalRecord(
        collection: String,
        recordId: String,
        payload: String
    ) = TallyOperationalRecordEntity(
        collectionName = collection,
        recordId = recordId,
        title = firstText("title", "name", "note", "person"),
        kind = firstText("kind", "type"),
        status = firstText("status"),
        amount = firstAmount("amount", "value", "target"),
        dateValue = firstText("due", "date", "createdAt", "updatedAt", "time"),
        accountId = firstText("account"),
        person = firstText("person"),
        groupId = firstText("groupId"),
        part = firstInt("part"),
        parts = firstInt("parts", "targetPerWeek"),
        direction = firstText("direction", "dir"),
        currency = firstText("currency"),
        payloadJson = payload
    )

    private fun JSONObject.firstText(vararg names: String): String =
        names.firstNotNullOfOrNull { name ->
            if (!has(name) || isNull(name)) null else opt(name)?.toString()?.takeIf { it.isNotBlank() }
        } ?: ""

    private fun JSONObject.firstAmount(vararg names: String): Long? =
        names.firstNotNullOfOrNull { name ->
            if (!has(name) || isNull(name)) null else decimal(opt(name))?.longExactOrNull()
        }

    private fun JSONObject.firstInt(vararg names: String): Int? =
        names.firstNotNullOfOrNull { name ->
            if (!has(name) || isNull(name)) null else opt(name)?.toString()?.toIntOrNull()
        }

    private fun decimal(value: Any?): BigDecimal? = try {
        when (value) {
            null, JSONObject.NULL -> null
            is BigDecimal -> value
            is Number, is String -> BigDecimal(value.toString())
            else -> null
        }
    } catch (_: NumberFormatException) {
        null
    }

    private fun BigDecimal.longExactOrNull(): Long? = try {
        longValueExact()
    } catch (_: ArithmeticException) {
        null
    }

    private fun uniqueId(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var suffix = 1
        var candidate: String
        do {
            candidate = "$base#$suffix"
            suffix++
        } while (!used.add(candidate))
        return candidate
    }

    private fun parseDate(value: String): Long? = try {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        parser.parse(value)?.time
    } catch (_: Exception) {
        null
    }
}
