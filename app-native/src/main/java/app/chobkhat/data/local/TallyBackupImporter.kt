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
        val accountIds = mutableSetOf<String>()
        val accounts = buildList {
            for (i in 0 until accountArray.length()) {
                val item = accountArray.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val uniqueId = uniqueId(id, accountIds)
                add(
                    AccountEntity(
                        id = uniqueId,
                        name = item.optString("name").ifBlank { "حساب واردشده" },
                        balanceMinor = item.optString("opening").toLongOrNull()
                            ?: item.optDouble("opening", 0.0).toLong(),
                        currencyCode = item.optString("currency").uppercase(Locale.ROOT).ifBlank { "IRR" },
                        archived = item.optBoolean("archived", false),
                        payloadJson = item.toString()
                    )
                )
            }
        }
        val transactionIds = mutableSetOf<String>()
        val transactions = buildList {
            for (i in 0 until txnArray.length()) {
                val item = txnArray.optJSONObject(i) ?: continue
                val originalId = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val id = uniqueId(originalId, transactionIds)
                val accountId = item.optString("account").takeIf { it in accountIds } ?: continue
                val date = item.optString("date")
                val timestamp = item.optLong("ts", 0L).takeIf { it > 0L } ?: parseDate(date) ?: continue
                val amount = item.optString("amount").toBigDecimalOrNull()
                    ?: BigDecimal.valueOf(item.optDouble("amount", 0.0))
                val title = item.optString("note").ifBlank {
                    item.optString("cat").ifBlank { item.optString("type").ifBlank { "تراکنش واردشده" } }
                }
                add(
                    TransactionEntity(
                        id = id,
                        accountId = accountId,
                        title = title,
                        amountMinor = amount.toLong(),
                        occurredAtEpochMillis = timestamp,
                        kind = item.optString("type", "expense"),
                        payloadJson = item.toString()
                    )
                )
            }
        }
        // Keep every Tally collection row verbatim, including fields this native release does not
        // understand yet. The normalized account/transaction rows are projections; these records
        // are the lossless source for future feature migrations and re-export.
        val records = mutableListOf<TallyBackupRecordEntity>()
        val usedRecordIds = mutableMapOf<String, MutableSet<String>>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val collection = keys.next()
            val value = root.opt(collection) ?: continue
            when (value) {
                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        val row = value.opt(i) ?: continue
                        val obj = row as? JSONObject
                        val baseId = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: i.toString()
                        val used = usedRecordIds.getOrPut(collection) { mutableSetOf() }
                        var recordId = baseId
                        var suffix = 1
                        while (!used.add(recordId)) {
                            recordId = "$baseId#$suffix"
                            suffix++
                        }
                        records += TallyBackupRecordEntity(collection, recordId, row.toString())
                    }
                }
                is JSONObject -> {
                    val used = usedRecordIds.getOrPut(collection) { mutableSetOf() }
                    var recordId = collection
                    var suffix = 1
                    while (!used.add(recordId)) {
                        recordId = "$collection#$suffix"
                        suffix++
                    }
                    records += TallyBackupRecordEntity(collection, recordId, value.toString())
                }
            }
        }

        db.withTransaction {
            db.accounts().deleteAll()
            db.transactions().deleteAll()
            db.accountSmsSenders().deleteAll()
            db.smsInbox().deleteAll()
            db.tallyBackup().clearRecords()
            db.accounts().insertAll(accounts)
            db.transactions().insertAll(transactions)
            db.tallyBackup().saveRecords(records)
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
