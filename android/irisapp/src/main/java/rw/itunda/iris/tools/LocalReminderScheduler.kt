package rw.itunda.iris.tools

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.Instant
import java.util.UUID

/**
 * Schedules a local reminder only after an explicit confirmation from the native UI.
 * The caller must also obtain POST_NOTIFICATIONS permission on Android 13+.
 */
class LocalReminderScheduler(private val context: Context) {
    fun schedule(reminder: PreparedReminder, userConfirmed: Boolean): UUID {
        check(userConfirmed) { "User confirmation is required before scheduling a reminder." }
        check(hasNotificationPermission()) { "Notification permission is not granted." }
        val dueAt = Instant.parse(reminder.dueAt)
        require(dueAt.isAfter(Instant.now())) { "Reminder time must be in the future." }
        val id = UUID.randomUUID()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(EXTRA_ID, id.toString())
            putExtra(EXTRA_TITLE, reminder.title)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAt.toEpochMilli(), pendingIntent)
        return id
    }

    fun cancel(id: UUID) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val CHANNEL_ID = "iris_local_reminders"
        const val EXTRA_ID = "iris.reminder.id"
        const val EXTRA_TITLE = "iris.reminder.title"
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val title = intent.getStringExtra(LocalReminderScheduler.EXTRA_TITLE)?.take(120) ?: return
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    LocalReminderScheduler.CHANNEL_ID,
                    "Iris reminders",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
        val id = intent.getStringExtra(LocalReminderScheduler.EXTRA_ID)?.hashCode() ?: title.hashCode()
        val notification = NotificationCompat.Builder(context, LocalReminderScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Iris reminder")
            .setContentText(title)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
