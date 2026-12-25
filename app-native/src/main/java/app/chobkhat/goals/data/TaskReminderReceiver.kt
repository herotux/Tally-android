package app.chobkhat.goals.data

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

object TaskReminderScheduler {
    private const val ACTION = "app.chobkhat.action.TASK_REMINDER"
    private const val CHANNEL_ID = "planner_task_reminders"

    fun schedule(context: Context, task: PlannerTaskEntity) {
        if (task.completed || !task.reminderEnabled || task.dueAtEpochDay == null) {
            cancel(context, task.id)
            return
        }
        val triggerAt = runCatching {
            val utc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = task.dueAtEpochDay * 86_400_000L
            }
            Calendar.getInstance().apply {
                clear()
                set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), 9, 0, 0)
            }.timeInMillis
        }.getOrNull() ?: return
        val scheduledAt = if (triggerAt <= System.currentTimeMillis()) System.currentTimeMillis() + 1_000L else triggerAt
        val pending = pendingIntent(context, task.id, task.title)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scheduledAt, pending)
    }

    fun cancel(context: Context, taskId: String) {
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("chobkhat://task-reminder/$taskId")
        }
        val pending = PendingIntent.getBroadcast(
            context, taskId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        NotificationManagerCompat.from(context).cancel(taskId.hashCode())
    }

    suspend fun scheduleAll(context: Context) {
        GoalsDatabase.get(context).goalsDao().getTasksWithReminders().forEach { schedule(context, it) }
    }

    internal fun show(context: Context, taskId: String, title: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "یادآوری کارها", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context, taskId.hashCode(), it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("یادآوری کار")
            .setContentText(title)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(taskId.hashCode(), notification) }
    }

    private fun pendingIntent(context: Context, taskId: String, title: String): PendingIntent {
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("chobkhat://task-reminder/$taskId")
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TASK_TITLE, title)
        }
        return PendingIntent.getBroadcast(
            context, taskId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    internal const val EXTRA_TASK_ID = "taskId"
    internal const val EXTRA_TASK_TITLE = "taskTitle"
    internal const val ACTION_REMIND = ACTION
}

class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
                    intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    TaskReminderScheduler.scheduleAll(context)
                } else {
                    val id = intent?.getStringExtra(TaskReminderScheduler.EXTRA_TASK_ID)
                    val title = intent?.getStringExtra(TaskReminderScheduler.EXTRA_TASK_TITLE)
                    if (id != null && !title.isNullOrBlank()) {
                        val task = GoalsDatabase.get(context).goalsDao().getTasksWithReminders()
                            .firstOrNull { it.id == id }
                        if (task != null && !task.completed) {
                            TaskReminderScheduler.show(context, id, title)
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
