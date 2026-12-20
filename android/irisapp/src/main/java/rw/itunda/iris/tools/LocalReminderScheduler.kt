package rw.itunda.iris.tools

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * Schedules local reminders only after explicit confirmation. Confirmed reminders are
 * persisted before the alarm is installed so Android can restore them after reboot.
 */
class LocalReminderScheduler(private val context: Context) {
    fun schedule(reminder: PreparedReminder, userConfirmed: Boolean): UUID {
        val dueAt = ReminderScheduleRules.validate(reminder, userConfirmed, System.currentTimeMillis())
        check(hasNotificationPermission()) { "Notification permission is not granted." }
        val id = UUID.randomUUID()
        val record = ReminderRecord(id, reminder.title, dueAt)
        check(ReminderStore(context).put(record)) { "Could not persist the reminder." }
        try {
            scheduleAlarm(context, record)
        } catch (error: Exception) {
            ReminderStore(context).remove(id)
            throw error
        }
        return id
    }

    fun reschedule(id: UUID, reminder: PreparedReminder, userConfirmed: Boolean): UUID {
        val dueAt = ReminderScheduleRules.validate(reminder, userConfirmed, System.currentTimeMillis())
        check(hasNotificationPermission()) { "Notification permission is not granted." }

        val store = ReminderStore(context)
        val previous = store.all().firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("The reminder no longer exists.")
        val replacement = ReminderRecord(UUID.randomUUID(), reminder.title, dueAt)

        // Keep the previous alarm and record intact until the replacement alarm is installed.
        scheduleAlarm(context, replacement)
        if (!store.replace(id, replacement)) {
            cancelAlarm(context, replacement.id)
            error("Could not update the saved reminder.")
        }
        cancelAlarm(context, previous.id)
        return replacement.id
    }

    fun cancel(id: UUID) {
        val store = ReminderStore(context)
        check(store.remove(id)) { "Could not remove the saved reminder." }
        cancelAlarm(context, id)
    }

    fun reminders(): List<ReminderRecord> = ReminderStore(context).all()

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val CHANNEL_ID = "iris_local_reminders"
        const val EXTRA_ID = "iris.reminder.id"
        const val EXTRA_TITLE = "iris.reminder.title"

        internal fun scheduleAlarm(context: Context, record: ReminderRecord) {
            val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                putExtra(EXTRA_ID, record.id.toString())
                putExtra(EXTRA_TITLE, record.title)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, record.id.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val alarmManager = context.getSystemService(AlarmManager::class.java)
                ?: error("Alarm service is unavailable.")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, record.dueAtEpochMillis, pendingIntent)
        }

        internal fun cancelAlarm(context: Context, id: UUID) {
            val intent = Intent(context, ReminderAlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context, id.hashCode(), intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return
            context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}

internal object ReminderScheduleRules {
    fun validate(reminder: PreparedReminder, userConfirmed: Boolean, nowMillis: Long): Long {
        check(userConfirmed) { "User confirmation is required before scheduling a reminder." }
        require(reminder.title.isNotBlank() && reminder.title.length <= 120) {
            "A reminder title must contain 1–120 characters."
        }
        val dueAt = Instant.parse(reminder.dueAt).toEpochMilli()
        require(dueAt > nowMillis) { "Reminder time must be in the future." }
        return dueAt
    }
}

internal data class ReminderRecord(val id: UUID, val title: String, val dueAtEpochMillis: Long)

/** Small app-private durable store; synchronous commits ensure persistence precedes alarms. */
private class ReminderStore(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("iris_local_reminders", Context.MODE_PRIVATE)

    @Synchronized
    fun put(record: ReminderRecord): Boolean = try {
        val records = all().filterNot { it.id == record.id }.toMutableList()
        records.add(record)
        preferences.edit().putString(KEY_RECORDS, encode(records)).commit()
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun remove(id: UUID): Boolean = try {
        preferences.edit().putString(KEY_RECORDS, encode(all().filterNot { it.id == id })).commit()
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun replace(oldId: UUID, replacement: ReminderRecord): Boolean {
        return try {
            val current = all()
            if (current.none { it.id == oldId }) {
                false
            } else {
                preferences.edit().putString(
                    KEY_RECORDS,
                    encode(current.filterNot { it.id == oldId || it.id == replacement.id } + replacement),
                ).commit()
            }
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun consume(id: UUID): ReminderRecord? {
        return try {
            val current = all()
            val record = current.firstOrNull { it.id == id } ?: return null
            val committed = preferences.edit()
                .putString(KEY_RECORDS, encode(current.filterNot { it.id == id }))
                .commit()
            if (committed) record else null
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun all(): List<ReminderRecord> {
        val raw = preferences.getString(KEY_RECORDS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    add(
                        ReminderRecord(
                            UUID.fromString(item.getString("id")),
                            item.getString("title").take(120),
                            item.getLong("dueAt"),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            // Do not silently overwrite a corrupt store; surface it to the caller.
            throw IllegalStateException("Saved reminders could not be read.")
        }
    }

    private fun encode(records: List<ReminderRecord>): String {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.id.toString())
                    .put("title", record.title)
                    .put("dueAt", record.dueAtEpochMillis),
            )
        }
        return array.toString()
    }

    private companion object {
        const val KEY_RECORDS = "records"
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val idText = intent.getStringExtra(LocalReminderScheduler.EXTRA_ID) ?: return
        val id = runCatching { UUID.fromString(idText) }.getOrNull() ?: return
        // Only deliver an active saved reminder. This also suppresses stale alarms left
        // behind by cancellation or a completed reschedule.
        val record = ReminderStore(context).consume(id) ?: return
        val title = record.title
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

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
        val notification = NotificationCompat.Builder(context, LocalReminderScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Iris reminder")
            .setContentText(title)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
    }
}

/** Android removes AlarmManager entries at reboot; restore only future, user-confirmed records. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Restore the alarm even if notification permission was revoked after scheduling.
        // The delivery receiver checks permission at fire time; keeping the alarm lets
        // the reminder still notify if permission is re-enabled before its due time.
        val store = ReminderStore(context)
        val now = System.currentTimeMillis()
        val records = runCatching { store.all() }.getOrElse { return }
        records.forEach { record ->
            if (record.dueAtEpochMillis <= now) {
                store.remove(record.id)
            } else {
                runCatching { LocalReminderScheduler.scheduleAlarm(context, record) }
            }
        }
    }
}