package app.chobkhat.data.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.SmsInboxEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

class IncomingSmsReceiver : BroadcastReceiver() {
    private fun normalizeSender(value: String): String {
        val normalized = value.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                else -> ch
            }
        }.joinToString("").lowercase().filter { it.isLetterOrDigit() }
        return when {
            normalized.startsWith("0098") -> "0" + normalized.drop(4)
            normalized.startsWith("98") && normalized.length >= 12 -> "0" + normalized.drop(2)
            else -> normalized
        }
    }
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
                if (parts.isEmpty()) return@launch
                val sender = parts.first().displayOriginatingAddress.orEmpty().trim()
                val body = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
                val receivedAt = parts.minOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()
                if (sender.isBlank() || body.isBlank()) return@launch

                val db = DatabaseProvider.get(context)
                // Only explicitly linked senders are accepted; normalize punctuation and Iranian number prefixes.
                val normalizedSender = normalizeSender(sender)
                val linkedAccounts = db.accountSmsSenders().findEnabledSenders().filter {
                    normalizeSender(it.sender) == normalizedSender
                }
                linkedAccounts.forEach { link ->
                    db.smsInbox().insert(
                        SmsInboxEntity(
                            id = UUID.nameUUIDFromBytes("$sender:$receivedAt:${link.accountId}".toByteArray()).toString(),
                            sender = sender,
                            body = body,
                            receivedAt = receivedAt,
                            accountId = link.accountId,
                            source = "sms"
                        )
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
