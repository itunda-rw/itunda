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
import android.os.Looper
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.concurrent.thread

/** Wakes itself with Android alarms, shows what is due, and books the next wake-up. */
class Manager(private val context: Context) {
    private val store = context.getSharedPreferences("manager", Context.MODE_PRIVATE)
    private val memory = Memory(context)
    val places = Places(context)
    private val leaving = Leaving(context)
    /** Minutes to get to an event: what they told him, else what the map says. */
    private val travel: Travel = { places.forEvent(it)?.travel ?: leaving.estimate(it)?.minutes }
    fun travelTo(event: Event): Int? = travel(event)
    private fun note(event: Event) = places.note(event, korean = false) +
        (if (places.forEvent(event)?.travel == null) leaveNote(event, leaving.estimate(event), korean = false) else "")
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    var enabled: Boolean
        get() = store.getBoolean("enabled", false)
        set(value) {
            store.edit().putBoolean("enabled", value).apply()
            run()
        }

    /** Whether an event's get-ready reminder rings like a call. */
    var callBefore: Boolean
        get() = store.getBoolean("callBefore", false)
        set(value) = store.edit().putBoolean("callBefore", value).apply()

    var prefs: Prefs
        get() = Prefs(
            LocalTime.ofSecondOfDay(store.getInt("morning", 7 * 3600).toLong()),
            LocalTime.ofSecondOfDay(store.getInt("evening", 22 * 3600).toLong()),
            store.getInt("lead", 60),
            store.getInt("ready", 30),
        )
        set(value) {
            store.edit()
                .putInt("morning", value.morning.toSecondOfDay())
                .putInt("evening", value.evening.toSecondOfDay())
                .putInt("lead", value.leadMinutes)
                .putInt("ready", value.readyMinutes)
                .apply()
            run()
        }

    /** Asks how things went, at a civil hour. */
    private fun reachOut(now: LocalDateTime) {
        if (canNotify() && now.hour in 9..21) Journal(context).takeDue(now)?.let { Reach.message(context, it) }
    }

    fun events(now: LocalDateTime = LocalDateTime.now()): List<Event> =
        readEvents(context, now.toLocalDate().atStartOfDay(), now.toLocalDate().plusDays(3).atStartOfDay())

    fun briefing(now: LocalDateTime = LocalDateTime.now()): String =
        if (!context.canReadCalendar()) "I can't see your calendar yet. Allow calendar access for Jason in Settings."
        else morningBrief(now.toLocalDate(), events(now), memory.tasks, prefs, travel, ::note)

    fun upcoming(now: LocalDateTime = LocalDateTime.now()): List<Event> = events(now).filter { it.end.isAfter(now) }

    fun evening(now: LocalDateTime = LocalDateTime.now()): String =
        if (!context.canReadCalendar()) "I can't see your calendar yet. Allow calendar access for Jason in Settings."
        else eveningBrief(now.toLocalDate(), events(now), memory.tasks, prefs, travel, ::note)

    /** The latest notification, so that tapping it can show it in full. */
    fun lastMessage(): Pair<String, String>? {
        val title = store.getString("title", null) ?: return null
        return title to store.getString("body", "")!!
    }

    fun run(now: LocalDateTime = LocalDateTime.now(), done: () -> Unit = {}) {
        // What is already known goes out at once. Working out the ways takes a while, so it comes after,
        // off the main thread and outside the lock, and then the alarms are booked again.
        nudge(now)
        done()
        if (!enabled || Looper.myLooper() == Looper.getMainLooper()) return
        if (runCatching { leaving.refresh(upcoming(now), now) }.getOrDefault(false)) nudge(now)
    }

    @Synchronized
    private fun nudge(now: LocalDateTime) {
        val wake = PendingIntent.getBroadcast(
            context, 0, Intent(context, ManagerReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        reachOut(now)
        if (!enabled) return alarms.cancel(wake)
        val events = events(now)
        // Forget keys older than yesterday; each key starts with its date.
        val cutoff = now.toLocalDate().minusDays(1).toString()
        val shown = store.getStringSet("shown", emptySet())!!.filter { it >= cutoff }.toMutableSet()
        if (canNotify()) {
            dueNudges(now, events, prefs, shown, travel).forEach {
                val about = when {
                    !callBefore -> null
                    it is Nudge.Before -> it.event.title
                    it is Nudge.Leave -> it.event.title + if (jasonKorean()) " 출발" else ", leaving"
                    else -> null
                }
                // Booked for now, so it rings at once.
                if (about != null) Calls(context).book(now, about, jasonKorean()) else show(it, events, now)
                shown += it.key
            }
        }
        if (canNotify()) {
            checkInDue(now, events, shown)?.let { (event, key) ->
                val question = checkInText(event.title, jasonKorean())
                // So that free chat knows what their answer is about.
                Journal(context).asked(question, event.title, now)
                Reach.message(context, question)
                shown += key
            }
        }
        store.edit().putStringSet("shown", shown).apply()

        val at = nextWake(now, events, prefs, travel).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        book(at, wake)
    }

    private fun book(at: Long, wake: PendingIntent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake)
        }
    }

    internal fun jasonKorean() = context.getSharedPreferences("jason", Context.MODE_PRIVATE).getBoolean("korean", false)

    fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** The map's estimate behind a "time to leave", when they have not said how long it takes. */
    private fun estimated(nudge: Nudge): Estimate? =
        (nudge as? Nudge.Leave)?.event?.takeIf { places.forEvent(it)?.travel == null }?.let(leaving::estimate)

    private fun show(nudge: Nudge, events: List<Event>, now: LocalDateTime) {
        val day = nudge.at.toLocalDate()
        val (title, body) = when (nudge) {
            is Nudge.Morning -> "Good morning. Here's your day" to morningBrief(day, events, memory.tasks, prefs, travel, ::note)
            is Nudge.Evening -> "Wrapping up today" to eveningBrief(day, events, memory.tasks, prefs, travel, ::note)
            is Nudge.Before -> "Up next: ${nudge.event.title}" to
                beforeText(now, nudge.event, travel(nudge.event), places.forEvent(nudge.event)?.items.orEmpty())
            is Nudge.Leave -> "Time to leave: ${nudge.event.title}" to
                leaveText(now, nudge.event, places.forEvent(nudge.event)?.items.orEmpty()) +
                (estimated(nudge)?.let { "\n${it.how} · ${it.spot.name}. Tap for the way." } ?: "")
        }
        store.edit().putString("title", title).putString("body", body).apply()
        ChatLog(context).add(mine = false, text = "$title\n$body")
        notifications.createNotificationChannel(
            NotificationChannel("manager", "Manager reminders", NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("reminder", true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Time to leave opens the way there.
        val tap = estimated(nudge)?.let { leaving.map(it.spot) } ?: open
        notifications.notify(
            nudge.key.hashCode(),
            Notification.Builder(context, "manager")
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(context.getColor(R.color.jason))
                .setContentTitle(title)
                .setContentText(body.lineSequence().first())
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(tap)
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
            var finished = false
            fun finish() {
                if (!finished) pending.finish()
                finished = true
            }
            try {
                // The system only waits a few seconds for a receiver, so it is let go before the slow part.
                Manager(context.applicationContext).run {
                    // A restart or an update drops alarms, so calls are booked again.
                    if (intent.action != null) Calls(context.applicationContext).rebook()
                    finish()
                }
            } finally {
                finish()
            }
        }
    }
}
