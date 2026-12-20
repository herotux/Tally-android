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
                if (!accountIds.add(id)) continue
                add(
                    AccountEntity(
                        id = id,
                        name = item.optString("name").ifBlank { "حساب واردشده" },
                        balanceMinor = item.optString("opening").toLongOrNull()
                            ?: item.optDouble("opening", 0.0).toLong(),
                        currencyCode = item.optString("currency").uppercase(Locale.ROOT).ifBlank { "IRR" },
                        archived = item.optBoolean("archived", false)
                    )
                )
            }
        }
        val transactions = buildList {
            for (i in 0 until txnArray.length()) {
                val item = txnArray.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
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
                        kind = item.optString("type", "expense")
                    )
                )
            }
        }
        val collections = listOf("accounts", "types", "cats", "txns", "loans", "assets")
        val records = mutableListOf<TallyBackupRecordEntity>()
        for (collection in collections) {
            val array = root.optJSONArray(collection) ?: continue
            for (i in 0 until array.length()) {
                val value = array.opt(i) ?: continue
                val obj = value as? JSONObject
                val recordId = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: i.toString()
                records += TallyBackupRecordEntity(collection, recordId, value.toString())
            }
        }
        root.optJSONObject("settings")?.let {
            records += TallyBackupRecordEntity("settings", "settings", it.toString())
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
