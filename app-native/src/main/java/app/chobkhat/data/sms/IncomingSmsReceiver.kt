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
                val hints = listOf("برداشت", "واریز", "خرید", "مانده", "کارت", "حساب", "انتقال", "تراکنش", "مبلغ")
                if (sender.isBlank() || body.isBlank() || hints.none { body.contains(it, ignoreCase = true) }) return@launch

                val db = DatabaseProvider.get(context)
                // Never collect a bank sender globally: the sender must have been explicitly linked to an account.
                val linkedAccounts = db.accountSmsSenders().findAccountsForSender(sender)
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
