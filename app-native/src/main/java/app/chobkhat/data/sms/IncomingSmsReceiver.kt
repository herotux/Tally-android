package app.chobkhat.data.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import app.chobkhat.data.local.DatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
                if (sender.isBlank() || body.isBlank()) return@launch

                val db = DatabaseProvider.get(context)
                SmsAccountRouter.store(
                    db = db,
                    sender = sender,
                    body = body,
                    receivedAt = receivedAt,
                    source = "sms"
                )
            } finally {
                pending.finish()
            }
        }
    }
}
