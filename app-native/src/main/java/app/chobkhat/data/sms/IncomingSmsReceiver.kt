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
                if (parts.isNotEmpty()) {
                    val sender = parts.first().displayOriginatingAddress.orEmpty()
                    val body = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
                    val receivedAt = parts.minOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()
                    val transactionHints = listOf("برداشت", "واریز", "خرید", "مانده", "کارت", "حساب", "انتقال", "تراکنش", "مبلغ")
                    val looksLikeTransaction = transactionHints.any { body.contains(it, ignoreCase = true) }
                    if (body.isNotBlank() && looksLikeTransaction) {
                        DatabaseProvider.get(context).smsInbox().insert(
                            SmsInboxEntity(
                                id = "$sender:$receivedAt:" + UUID.randomUUID().toString(),
                                sender = sender,
                                body = body,
                                receivedAt = receivedAt
                            )
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
