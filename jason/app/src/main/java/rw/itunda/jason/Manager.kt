package rw.itunda.jason

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.concurrent.thread

/** Wakes itself with Android alarms, shows what is due, and books the next wake-up. */
class Manager(private val context: Context) {
    private val store = context.getSharedPreferences("manager", Context.MODE_PRIVATE)
    private val memory = Memory(context)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    var enabled: Boolean
        get() = store.getBoolean("enabled", false)
        set(value) {
            store.edit().putBoolean("enabled", value).apply()
            run()
        }

    var prefs: Prefs
        get() = Prefs(
            LocalTime.ofSecondOfDay(store.getInt("morning", 7 * 3600).toLong()),
            LocalTime.ofSecondOfDay(store.getInt("evening", 22 * 3600).toLong()),
            store.getInt("lead", 60),
        )
        set(value) {
            store.edit()
                .putInt("morning", value.morning.toSecondOfDay())
                .putInt("evening", value.evening.toSecondOfDay())
                .putInt("lead", value.leadMinutes)
                .apply()
            run()
        }

    /** Ring before events, not only send a message. */
    var callBefore: Boolean
        get() = store.getBoolean("callBefore", false)
        set(value) = store.edit().putBoolean("callBefore", value).apply()

    private fun calls(): List<Long> = store.getStringSet("calls", emptySet())!!.map { it.toLong() }.sorted()

    /** Books a call the person asked for. */
    fun callAt(millis: Long) {
        store.edit().putStringSet("calls", (calls() + millis).map { it.toString() }.toSet()).commit()
        run()
    }

    fun cancelCalls() = store.edit().remove("calls").apply()

    /** Rings for calls that are due, and asks how things went at a civil hour. */
    private fun reachOut(now: LocalDateTime) {
        if (!canNotify()) return
        val millis = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val (due, later) = calls().partition { it <= millis }
        if (due.isNotEmpty()) {
            store.edit().putStringSet("calls", later.map { it.toString() }.toSet()).commit()
            // One much too late, say after the phone was off, is dropped.
            if (millis - due.last() < 15 * 60_000) Reach.call(context, "You asked me to call you.")
        }
        if (now.hour in 9..21) Journal(context).takeDue(now)?.let { Reach.message(context, it) }
    }

    fun events(now: LocalDateTime = LocalDateTime.now()): List<Event> =
        readEvents(context, now.toLocalDate().atStartOfDay(), now.toLocalDate().plusDays(3).atStartOfDay())

    fun briefing(now: LocalDateTime = LocalDateTime.now()): String =
        if (!context.canReadCalendar()) "I can't see your calendar yet. Allow calendar access for Jason in Settings."
        else morningBrief(now.toLocalDate(), events(now), memory.tasks, prefs)

    fun upcoming(now: LocalDateTime = LocalDateTime.now()): List<Event> = events(now).filter { it.end.isAfter(now) }

    fun evening(now: LocalDateTime = LocalDateTime.now()): String =
        if (!context.canReadCalendar()) "I can't see your calendar yet. Allow calendar access for Jason in Settings."
        else eveningBrief(now.toLocalDate(), events(now), memory.tasks, prefs)

    /** The latest notification, so that tapping it can show it in full. */
    fun lastMessage(): Pair<String, String>? {
        val title = store.getString("title", null) ?: return null
        return title to store.getString("body", "")!!
    }

    @Synchronized
    fun run(now: LocalDateTime = LocalDateTime.now()) {
        val wake = PendingIntent.getBroadcast(
            context, 0, Intent(context, ManagerReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        reachOut(now)
        val nextCall = calls().firstOrNull()
        if (!enabled) {
            if (nextCall == null) alarms.cancel(wake) else book(nextCall, wake)
            return
        }
        val events = events(now)
        // Forget keys older than yesterday; each key starts with its date.
        val cutoff = now.toLocalDate().minusDays(1).toString()
        val shown = store.getStringSet("shown", emptySet())!!.filter { it >= cutoff }.toMutableSet()
        if (canNotify()) {
            dueNudges(now, events, prefs, shown).forEach {
                show(it, events, now)
                shown += it.key
            }
        }
        store.edit().putStringSet("shown", shown).apply()

        val at = nextWake(now, events, prefs).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        book(minOf(at, nextCall ?: at), wake)
    }

    private fun book(at: Long, wake: PendingIntent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
        }
    }

    fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun show(nudge: Nudge, events: List<Event>, now: LocalDateTime) {
        val day = nudge.at.toLocalDate()
        val (title, body) = when (nudge) {
            is Nudge.Morning -> "Good morning. Here's your day" to morningBrief(day, events, memory.tasks, prefs)
            is Nudge.Evening -> "Wrapping up today" to eveningBrief(day, events, memory.tasks, prefs)
            is Nudge.Before -> "Up next: ${nudge.event.title}" to beforeText(now, nudge.event)
        }
        store.edit().putString("title", title).putString("body", body).apply()
        if (nudge is Nudge.Before && callBefore) return Reach.call(context, body)
        ChatLog(context).add(mine = false, text = "$title\n$body")
        notifications.createNotificationChannel(
            NotificationChannel("manager", "Manager reminders", NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("reminder", true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            nudge.key.hashCode(),
            Notification.Builder(context, "manager")
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(context.getColor(R.color.jason))
                .setContentTitle(title)
                .setContentText(body.lineSequence().first())
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** The alarm, and also reboot, app update and clock changes, all of which drop or shift alarms. */
class ManagerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        thread {
            try {
                Manager(context.applicationContext).run()
            } finally {
                pending.finish()
            }
        }
    }
}
