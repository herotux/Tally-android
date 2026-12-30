package app.chobkhat.data.sms

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.chobkhat.data.local.DatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Reads transaction notifications only from the official Blu Android package.
 * The legacy Tally parser explicitly trusted com.samanpr.blu rather than any app
 * whose package name happened to contain the word "blu".
 */
class BluNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluPackage = "com.samanpr.blu"

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != bluPackage) return
        val notification = sbn.notification ?: return
        if ((notification.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT)) != 0) return
        val extras = notification.extras ?: return

        val parts = mutableListOf<String>()
        fun add(value: CharSequence?) {
            value?.toString()?.trim()?.takeIf { it.isNotBlank() && it !in parts }?.let(parts::add)
        }
        add(extras.getCharSequence(Notification.EXTRA_TITLE))
        add(extras.getCharSequence(Notification.EXTRA_TEXT))
        add(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        add(extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach(::add)
        val textValue = parts.joinToString("\n")
        if (textValue.isBlank()) return

        // Only route; transaction interpretation remains inside the dedicated Blu parser.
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
