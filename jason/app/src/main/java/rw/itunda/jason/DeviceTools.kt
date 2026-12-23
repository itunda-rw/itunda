package rw.itunda.jason

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Something Jason wants to change. Nothing happens until the person says yes. */
sealed class Action(val question: String) {
    class Event(val title: String, val start: LocalDateTime, val minutes: Int) :
        Action("Should I add \"$title\" on ${start.format(PRETTY)}?")
    class Alarm(val hour: Int, val minute: Int, val label: String) :
        Action("Should I set an alarm for %d:%02d %s?".format((hour + 11) % 12 + 1, minute, if (hour < 12) "AM" else "PM"))
    class Timer(val seconds: Int, val label: String) :
        Action("Should I start a timer for ${duration(seconds)}?")
}

private fun duration(seconds: Int) = listOfNotNull(
    (seconds / 3600).takeIf { it > 0 }?.let { "$it h" },
    (seconds % 3600 / 60).takeIf { it > 0 }?.let { "$it min" },
    (seconds % 60).takeIf { it > 0 }?.let { "$it sec" },
).joinToString(" ")

private val PRETTY = DateTimeFormatter.ofPattern("EEE d MMM 'at' h:mm a", Locale.US)
private const val ASKED = "The user is being asked yes or no. It is NOT done yet."

class DeviceTools(private val context: Context, private val propose: (Action) -> Unit) : ToolSet {
    private val memory = Memory(context)

    @Tool(description = "Read the user's calendar events")
    fun listCalendarEvents(
        @ToolParam(description = "First day, as yyyy-MM-dd") startDate: String,
        @ToolParam(description = "How many days to read, 1 to 31") days: Int,
    ): String {
        if (!context.canReadCalendar()) return "Calendar permission is not granted."
        val start = parseStamp("$startDate 00:00") ?: return "Bad date. Use yyyy-MM-dd."
        val events = readEvents(context, start, start.plusDays(days.coerceIn(1, 31).toLong())).take(30)
        return if (events.isEmpty()) "No events." else events.joinToString("\n") { "${it.start.toLocalDate()} ${it.line()}" }
    }

    @Tool(description = "Add a to-do to the user's list")
    fun addTask(@ToolParam(description = "What needs doing") task: String): String {
        memory.addTask(task)
        return "Saved to the to-do list."
    }

    @Tool(description = "List the user's open to-dos")
    fun listTasks(): String = memory.tasks.joinToString("\n").ifEmpty { "No open to-dos." }

    @Tool(description = "Mark one to-do as done")
    fun completeTask(@ToolParam(description = "Words from that to-do") task: String): String =
        memory.completeTask(task)?.let { "Done: $it" } ?: "No single to-do matches. Use listTasks first."

    @Tool(description = "Remember a lasting fact or preference about the user")
    fun rememberAboutUser(@ToolParam(description = "One short sentence") fact: String): String {
        memory.remember(fact)
        return "Remembered."
    }

    @Tool(description = "Propose a new calendar event for the user to confirm")
    fun addCalendarEvent(
        @ToolParam(description = "Event title") title: String,
        @ToolParam(description = "Start, as yyyy-MM-dd HH:mm in 24-hour local time") start: String,
        @ToolParam(description = "Length in minutes") durationMinutes: Int,
    ): String {
        val at = parseStamp(start) ?: return "Bad start time. Use yyyy-MM-dd HH:mm."
        propose(Action.Event(title, at, durationMinutes.coerceIn(5, 1440)))
        return ASKED
    }

    @Tool(description = "Propose an alarm for the user to confirm. It rings at the next time this clock time occurs.")
    fun setAlarm(
        @ToolParam(description = "Hour 0-23") hour: Int,
        @ToolParam(description = "Minute 0-59") minute: Int,
        @ToolParam(description = "Short label") label: String,
    ): String {
        if (hour !in 0..23 || minute !in 0..59) return "Bad time."
        propose(Action.Alarm(hour, minute, label))
        return ASKED
    }

    @Tool(description = "Propose a countdown timer for the user to confirm")
    fun startTimer(
        @ToolParam(description = "Length in seconds") seconds: Int,
        @ToolParam(description = "Short label") label: String,
    ): String {
        if (seconds !in 1..86_400) return "A timer can be 1 second to 24 hours."
        propose(Action.Timer(seconds, label))
        return ASKED
    }

    @Tool(description = "Change when the daily morning or evening briefing happens")
    fun setBriefingTime(
        @ToolParam(description = "morning or evening") which: String,
        @ToolParam(description = "Time as HH:mm in 24-hour time") time: String,
    ): String {
        val at = runCatching { LocalTime.parse(time.trim().padStart(5, '0')) }.getOrNull() ?: return "Bad time. Use HH:mm."
        val manager = Manager(context)
        manager.prefs = when (which.trim().lowercase()) {
            "morning" -> manager.prefs.copy(morning = at)
            "evening" -> manager.prefs.copy(evening = at)
            else -> return "Say morning or evening."
        }
        return "Changed."
    }

    @Tool(description = "Change how many minutes before an event the user is reminded to get ready")
    fun setReminderMinutes(@ToolParam(description = "Minutes, 5 to 240") minutes: Int): String {
        val manager = Manager(context)
        manager.prefs = manager.prefs.copy(leadMinutes = minutes.coerceIn(5, 240))
        return "Changed."
    }

    @Tool(description = "Turn all reminders and briefings on or off")
    fun setReminders(@ToolParam(description = "true for on") on: Boolean): String {
        Manager(context).enabled = on
        return if (on) "Reminders are on." else "Reminders are off."
    }

    @Tool(description = "Turn Jason's speaking voice on or off")
    fun setVoice(@ToolParam(description = "true for on") on: Boolean): String {
        context.getSharedPreferences("jason", Context.MODE_PRIVATE).edit().putBoolean("voice", on).apply()
        return "Changed."
    }

    @Tool(description = "Forget something remembered about the user")
    fun forgetAboutUser(@ToolParam(description = "Words from that fact") words: String): String {
        val match = memory.facts.filter { words.isNotBlank() && it.contains(words.trim(), true) }.singleOrNull()
            ?: return "Nothing single matches that."
        memory.forget(match)
        return "Forgotten."
    }

    /** Runs a confirmed action and returns what to tell the person. */
    fun perform(action: Action): String = runCatching {
        when (action) {
            is Action.Event -> insert(action)
            is Action.Alarm -> clock(
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, action.label),
            )
            is Action.Timer -> clock(
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, action.seconds)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, action.label),
            )
        }
    }.getOrElse { "That didn't work: ${it.message}" }

    private fun clock(intent: Intent): String {
        context.startActivity(intent.putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Done. It's in your Clock app."
    }

    private fun insert(e: Action.Event): String {
        if (!context.canReadCalendar()) return "Allow calendar access first."
        val cal = CalendarContract.Calendars.CONTENT_URI
        val columns = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
        val writable = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}" +
            " AND ${CalendarContract.Calendars.VISIBLE} = 1"
        val (id, name) = context.contentResolver
            .query(cal, columns, writable, null, "${CalendarContract.Calendars.IS_PRIMARY} DESC")
            ?.use { if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null }
            ?: return "No writable calendar found on this phone."
        val from = e.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, id)
            put(CalendarContract.Events.TITLE, e.title)
            put(CalendarContract.Events.DTSTART, from)
            put(CalendarContract.Events.DTEND, from + e.minutes * 60_000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }
        context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) ?: return "The calendar refused the event."
        return "Done. I added it to your $name calendar."
    }
}
