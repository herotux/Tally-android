package app.chobkhat.data.local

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

        val balances = accountRows.associate { it.first.id to it.second }.toMutableMap()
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
            transactions += TransactionEntity(
                id = uniqueId(originalId, usedTransactionIds),
                accountId = accountId,
                title = title,
                amountMinor = amount,
                occurredAtEpochMillis = timestamp,
                kind = kind,
                payloadJson = item.toString()
            )

            // Match Tally's applyEntry() balance rules, including both sides of transfers.
            when (kind) {
                "expense" -> balances[accountId] = (balances[accountId] ?: 0L) - amount
                "income", "adjust" -> balances[accountId] = (balances[accountId] ?: 0L) + amount
                "transfer" -> {
                    balances[accountId] = (balances[accountId] ?: 0L) - amount
                    val destination = accountIdMap[item.optString("to")]
                    if (destination != null) {
                        val received = decimal(item.opt("toAmount"))?.longExactOrNull() ?: amount
                        balances[destination] = (balances[destination] ?: 0L) + received
                    }
                }
                "loan" -> {
                    val delta = if (item.optString("dir") == "in") amount else -amount
                    balances[accountId] = (balances[accountId] ?: 0L) + delta
                }
            }
        }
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
