package app.chobkhat.data.sms

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.chobkhat.data.local.DatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BluNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!sbn.packageName.lowercase().contains("blu")) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (body.isBlank()) return
        val textValue = listOf(title, body).filter { it.isNotBlank() }.joinToString(" — ")
        val hints = listOf("برداشت", "واریز", "خرید", "انتقال", "تراکنش", "مبلغ", "پرداخت")
        if (hints.none { textValue.contains(it, ignoreCase = true) }) return

        scope.launch {
            val db = DatabaseProvider.get(applicationContext)
            SmsAccountRouter.store(
                db = db,
                sender = "notification:blu",
                body = textValue,
                receivedAt = sbn.postTime,
                source = "notification"
            )
        }
    }
}
