package app.chobkhat.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import app.chobkhat.data.local.ChobKhatDatabase
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Imports recent messages; the router filters linked senders and prevents duplicate inbox rows. */
object SmsImportManager {
    suspend fun importRecent(context: Context, db: ChobKhatDatabase, limit: Int = 3000): Int = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("اجازه خواندن پیامک‌ها داده نشده است.")
        }
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        var scanned = 0
        context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, projection, null, null, "${Telephony.Sms.DATE} DESC")?.use { cursor ->
            val addressIndex = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
            val bodyIndex = cursor.getColumnIndex(Telephony.Sms.BODY)
            val dateIndex = cursor.getColumnIndex(Telephony.Sms.DATE)
            if (addressIndex < 0 || bodyIndex < 0 || dateIndex < 0) throw IllegalStateException("ساختار پیامک‌های دستگاه قابل خواندن نیست.")
            while (cursor.moveToNext() && scanned < limit) {
                val sender = cursor.getString(addressIndex).orEmpty().trim()
                val body = cursor.getString(bodyIndex).orEmpty()
                val receivedAt = cursor.getLong(dateIndex)
                if (sender.isNotBlank() && body.isNotBlank()) SmsAccountRouter.store(db, sender, body, receivedAt, "sms_import")
                scanned++
            }
        } ?: throw IllegalStateException("دسترسی به صندوق پیامک‌ها ممکن نشد.")
        scanned
    }
}
