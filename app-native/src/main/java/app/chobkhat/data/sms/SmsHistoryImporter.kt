package app.chobkhat.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.SmsInboxEntity
import android.icu.util.Calendar
import android.icu.util.ULocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SmsImportResult(
    val scanned: Int,
    val imported: Int,
    val duplicates: Int,
    val ignoredSenders: Int,
    val linkedSenderCount: Int
)

object SmsHistoryImporter {
    suspend fun importRange(context: Context, startDate: String, endDate: String): SmsImportResult =
        withContext(Dispatchers.IO) {
            check(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
                "برای خواندن پیامک‌های قبلی، اجازه خواندن پیامک لازم است."
            }
            val locale = ULocale("fa_IR@calendar=persian;numbers=latn")
            val start = app.chobkhat.core.date.financeDateMillis(startDate)
                ?: error("تاریخ شروع معتبر نیست.")
            val end = app.chobkhat.core.date.financeDateMillis(endDate)
                ?: error("تاریخ پایان معتبر نیست.")
            require(start <= end) { "تاریخ شروع نباید بعد از تاریخ پایان باشد." }
            val startAt = Calendar.getInstance(locale).apply {
                timeInMillis = start
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val endExclusive = Calendar.getInstance(locale).apply {
                timeInMillis = end
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_MONTH, 1)
            }.timeInMillis

            val db = DatabaseProvider.get(context)
            val linked = db.accountSmsSenders().findEnabledSenders()
                .groupBy { SmsSenderNormalizer.normalize(it.sender) }
                .filterKeys { it.isNotBlank() }
            if (linked.isEmpty()) return@withContext SmsImportResult(0, 0, 0, 0, 0)

            var scanned = 0
            var imported = 0
            var duplicates = 0
            var ignored = 0
            val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
            val selection = "${Telephony.Sms.DATE} >= ? AND ${Telephony.Sms.DATE} < ?"
            val args = arrayOf(startAt.toString(), endExclusive.toString())
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI, projection, selection, args, "${Telephony.Sms.DATE} ASC"
            )?.use { cursor ->
                val addressColumn = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyColumn = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateColumn = cursor.getColumnIndex(Telephony.Sms.DATE)
                if (addressColumn < 0 || bodyColumn < 0 || dateColumn < 0) {
                    error("ساختار صندوق پیامک گوشی قابل خواندن نیست.")
                }
                while (cursor.moveToNext()) {
                    scanned++
                    val sender = cursor.getString(addressColumn).orEmpty().trim()
                    val body = cursor.getString(bodyColumn).orEmpty()
                    val receivedAt = cursor.getLong(dateColumn)
                    if (sender.isBlank() || body.isBlank()) continue
                    val matches = linked[SmsSenderNormalizer.normalize(sender)]
                    if (matches.isNullOrEmpty()) {
                        ignored++
                        continue
                    }
                    matches.distinctBy { it.accountId }.forEach { link ->
                        val canonicalId = SmsSenderNormalizer.messageId(sender, receivedAt, link.accountId, body)
                        val previousId = SmsSenderNormalizer.previousMessageId(sender, receivedAt, link.accountId)
                        val legacyId = SmsSenderNormalizer.legacyMessageId(sender, receivedAt, link.accountId)
                        if (db.smsInbox().get(canonicalId) != null ||
                            db.smsInbox().get(previousId) != null ||
                            (legacyId != previousId && db.smsInbox().get(legacyId) != null)) {
                            duplicates++
                        } else {
                            val inserted = db.smsInbox().insert(
                                SmsInboxEntity(
                                    id = canonicalId,
                                    sender = sender,
                                    body = body,
                                    receivedAt = receivedAt,
                                    accountId = link.accountId,
                                    source = "sms"
                                )
                            )
                            if (inserted == -1L) duplicates++ else imported++
                        }
                    }
                }
            } ?: error("دسترسی به صندوق پیامک گوشی ممکن نیست.")
            SmsImportResult(scanned, imported, duplicates, ignored, linked.size)
        }
}
