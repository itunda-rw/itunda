package rw.itunda.jason

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Something Jason wants to change. Nothing happens until the person taps Confirm. */
sealed class Action(val summary: String) {
    class Event(val title: String, val start: LocalDateTime, val minutes: Int) :
        Action("Add to calendar: $title, ${start.format(PRETTY)} ($minutes min)")
    class Alarm(val hour: Int, val minute: Int, val label: String) :
        Action("Set alarm: %02d:%02d %s".format(hour, minute, label))
    class Timer(val seconds: Int, val label: String) :
        Action("Start timer: ${seconds / 60} min ${seconds % 60} s $label")
}

private val PRETTY = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")
private const val ASKED = "Shown to the user with a Confirm button. It is NOT done yet. Tell them to tap Confirm."

class DeviceTools(private val context: Context, private val propose: (Action) -> Unit) : ToolSet {

    @Tool(description = "Read the user's calendar events")
    fun listCalendarEvents(
        @ToolParam(description = "First day, as yyyy-MM-dd") startDate: String,
        @ToolParam(description = "How many days to read, 1 to 31") days: Int,
    ): String {
        if (!canUseCalendar()) return "Calendar permission is not granted."
        val start = parseStamp("$startDate 00:00") ?: return "Bad date. Use yyyy-MM-dd."
        val zone = ZoneId.systemDefault()
        val from = start.atZone(zone).toInstant().toEpochMilli()
        val to = start.plusDays(days.coerceIn(1, 31).toLong()).atZone(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        val columns = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY)
        val out = mutableListOf<String>()
        context.contentResolver.query(uri, columns, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
            while (c.moveToNext() && out.size < 30) {
                val allDay = c.getInt(2) == 1
                // All-day events are stored at UTC midnight.
                val at = Instant.ofEpochMilli(c.getLong(1)).atZone(if (allDay) ZoneId.of("UTC") else zone)
                val whenText = if (allDay) "${at.toLocalDate()} all day" else at.toLocalDateTime().format(PRETTY)
                out += "$whenText: ${c.getString(0) ?: "(no title)"}"
            }
        }
        return if (out.isEmpty()) "No events." else out.joinToString("\n")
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

    private fun canUseCalendar() =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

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
        return "Sent to your Clock app."
    }

    private fun insert(e: Action.Event): String {
        if (!canUseCalendar()) return "Allow calendar access first."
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
        return "Added to your $name calendar."
    }
}
