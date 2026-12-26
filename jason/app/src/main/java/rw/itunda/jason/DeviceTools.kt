package rw.itunda.jason

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import java.time.LocalDateTime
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
/** Makes the changes the person has confirmed. */
class DeviceTools(private val context: Context) {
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
