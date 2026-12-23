package app.chobkhat.data.reminder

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
import app.chobkhat.R
import app.chobkhat.core.date.financeDateLabel
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.core.date.financeTodayDate
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.FinancialCommitmentEntity
import app.chobkhat.data.local.installmentTotalDueMinor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object InstallmentReminderScheduler {
    private const val ACTION_REMIND = "app.chobkhat.action.INSTALLMENT_REMINDER"
    private const val EXTRA_COMMITMENT_ID = "commitmentId"
    private const val CHANNEL_ID = "installment_due_dates"

    fun schedule(context: Context, row: FinancialCommitmentEntity) {
        if (row.kind != "installment" || row.status != "open" || row.dueDate.isBlank()) return
        val dueMillis = financeDateMillis(row.dueDate) ?: return
        val now = System.currentTimeMillis()
        val dueCalendar = Calendar.getInstance().apply {
            timeInMillis = dueMillis
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var triggerAt = dueCalendar.timeInMillis
        if (triggerAt <= now) {
            dueCalendar.timeInMillis = now
            dueCalendar.add(Calendar.DAY_OF_MONTH, 1)
            dueCalendar.set(Calendar.HOUR_OF_DAY, 9)
            dueCalendar.set(Calendar.MINUTE, 0)
            dueCalendar.set(Calendar.SECOND, 0)
            dueCalendar.set(Calendar.MILLISECOND, 0)
            triggerAt = dueCalendar.timeInMillis
        }
        scheduleAt(context, row.id, triggerAt)
    }

    fun cancel(context: Context, commitmentId: String) {
        val intent = reminderIntent(context, commitmentId)
        val pending = PendingIntent.getBroadcast(
            context, commitmentId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        NotificationManagerCompat.from(context).cancel(commitmentId.hashCode())
    }

    fun scheduleAllOpen(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val rows = DatabaseProvider.get(context).financialCommitments()
                    .getByKindAndStatus("installment", "open")
                rows.forEach { schedule(context, it) }
            }
        }
    }

    internal fun scheduleNextDay(context: Context, row: FinancialCommitmentEntity) {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
        }
        scheduleAt(context, row.id, calendar.timeInMillis)
    }

    internal fun notifyDue(context: Context, row: FinancialCommitmentEntity, remainingMinor: Long) {
        ensureChannel(context)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(
                context, row.id.hashCode(), it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val overdue = row.dueDate < financeTodayDate()
        val title = if (overdue) "قسط معوق" else "سررسید قسط"
        val body = buildString {
            append(row.title)
            if (row.part > 0) append(" · قسط ${row.part} از ${row.parts}")
            append(" · مانده ")
            append(formatAmount(remainingMinor))
            append(" · سررسید ")
            append(financeDateLabel(row.dueDate))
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
        runCatching { NotificationManagerCompat.from(context).notify(row.id.hashCode(), notification) }
    }

    private fun scheduleAt(context: Context, commitmentId: String, triggerAt: Long) {
        val pending = PendingIntent.getBroadcast(
            context, commitmentId.hashCode(), reminderIntent(context, commitmentId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    private fun reminderIntent(context: Context, commitmentId: String) =
        Intent(context, InstallmentReminderReceiver::class.java).apply {
            action = ACTION_REMIND
            data = Uri.parse("chobkhat://installment-reminder/$commitmentId")
            putExtra(EXTRA_COMMITMENT_ID, commitmentId)
        }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "یادآوری اقساط", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "یادآوری سررسید و اقساط پرداخت‌نشده"
                    }
                )
            }
        }
    }

    internal const val EXTRA_ID = EXTRA_COMMITMENT_ID
    internal const val ACTION = ACTION_REMIND
}

class InstallmentReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val commitmentId = intent?.getStringExtra(InstallmentReminderScheduler.EXTRA_ID)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (commitmentId != null) {
                    val db = DatabaseProvider.get(context)
                    val row = db.financialCommitments().get(commitmentId)
                    if (row != null && row.kind == "installment" && row.status == "open") {
                        val individual = db.financialCommitmentPayments().getForCommitment(row.id).sumOf { it.amountMinor }
                        val allocated = db.financialCommitmentPaymentAllocations().getForCommitment(row.id).sumOf { it.amountMinor }
                        val remaining = (installmentTotalDueMinor(row, financeTodayDate()) - individual - allocated).coerceAtLeast(0L)
                        if (remaining > 0L) {
                            InstallmentReminderScheduler.notifyDue(context, row, remaining)
                            InstallmentReminderScheduler.scheduleNextDay(context, row)
                        }
                    }
                } else if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
                    intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    InstallmentReminderScheduler.scheduleAllOpen(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
