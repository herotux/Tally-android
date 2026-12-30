package app.chobkhat.vehicles

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.chobkhat.data.local.DatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object VehicleReminderScheduler {
    private const val ACTION = "app.chobkhat.action.VEHICLE_REMINDER"
    private const val CHANNEL_ID = "vehicle_maintenance_reminders"
    private const val EXTRA_ID = "vehicleReminderId"
    private const val EXTRA_TITLE = "vehicleReminderTitle"
    private const val EXTRA_BODY = "vehicleReminderBody"

    fun scheduleDocument(context: Context, item: VehicleDocumentEntity, vehicleName: String) {
        val expiry = item.expiryAt ?: return cancel(context, "document", item.id)
        val trigger = Calendar.getInstance().apply {
            timeInMillis = expiry
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -30)
        }.timeInMillis
        val whenToNotify = if (trigger > System.currentTimeMillis()) trigger else Calendar.getInstance().apply {
            timeInMillis = expiry
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if (whenToNotify <= System.currentTimeMillis()) return cancel(context, "document", item.id)
        val title = "یادآوری مدرک خودرو"
        val body = if (trigger > System.currentTimeMillis()) "$vehicleName • ${item.title} تا ۳۰ روز دیگر منقضی می‌شود."
            else "$vehicleName • موعد انقضای ${item.title} فرا رسیده است."
        schedule(context, "document", item.id, whenToNotify, title, body)
    }

    fun scheduleService(context: Context, item: VehicleServiceEntity, vehicleName: String) {
        val due = item.nextDueAt ?: return cancel(context, "service", item.id)
        val trigger = Calendar.getInstance().apply {
            timeInMillis = due
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if (trigger <= System.currentTimeMillis()) return cancel(context, "service", item.id)
        schedule(context, "service", item.id, trigger, "یادآوری سرویس خودرو", "$vehicleName • زمان ${item.title} رسیده است.")
    }

    private fun schedule(context: Context, kind: String, id: String, at: Long, title: String, body: String) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, kind, id, title, body))
    }

    fun cancel(context: Context, kind: String, id: String) {
        val intent = Intent(context, VehicleReminderReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("chobkhat://vehicle-reminder/$kind/$id")
        }
        val pending = PendingIntent.getBroadcast(context, intent.dataString.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        NotificationManagerCompat.from(context).cancel(intent.dataString.hashCode())
    }

    private fun pending(context: Context, kind: String, id: String, title: String, body: String): PendingIntent {
        val intent = Intent(context, VehicleReminderReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("chobkhat://vehicle-reminder/$kind/$id")
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
        }
        return PendingIntent.getBroadcast(context, intent.dataString.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    suspend fun scheduleAll(context: Context) {
        val dao = VehicleDatabase.get(context).vehicles()
        dao.getAllDocuments().forEach { item ->
            val vehicle = dao.getVehicle(item.vehicleId)
            if (vehicle != null && !vehicle.archived) scheduleDocument(context, item, vehicle.name)
        }
        dao.getAllServices().forEach { item ->
            val vehicle = dao.getVehicle(item.vehicleId)
            if (vehicle != null && !vehicle.archived) scheduleService(context, item, vehicle.name)
        }
    }

    internal fun show(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "یادآوری خودرو", NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
        val id = intent.getStringExtra(EXTRA_ID).orEmpty().hashCode()
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "یادآوری خودرو"
        val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(context, id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    internal const val ACTION_REMINDER = ACTION
}

class VehicleReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
                    intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    VehicleReminderScheduler.scheduleAll(context)
                } else if (intent?.action == VehicleReminderScheduler.ACTION_REMINDER) {
                    VehicleReminderScheduler.show(context, intent)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
