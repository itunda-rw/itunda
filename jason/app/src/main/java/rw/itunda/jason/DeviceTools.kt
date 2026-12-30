package rw.itunda.jason

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Something Jason wants to change. Nothing happens until the person says yes. */
sealed class Action {
    class Event(val title: String, val start: LocalDateTime, val minutes: Int) : Action()
    /** Jason calls, instead of an alarm in the Clock app. */
    /** [asks] replaces the usual question, where there is more to say than the time. */
    class Alarm(val at: LocalDateTime, val about: String, val daily: Boolean = false, val asks: String? = null) : Action()
    class Cancel(val event: rw.itunda.jason.Event) : Action()
    class Move(val event: rw.itunda.jason.Event, val to: LocalDateTime) : Action()
    class Timer(val seconds: Int, val label: String) : Action()

    fun question(korean: Boolean): String = when (this) {
        is Event -> if (korean) "${koDate(start)}에 \"$title\" 추가할까?" else "Should I add \"$title\" on ${start.format(PRETTY)}?"
        is Alarm -> asks ?: run {
            val why = about.takeIf { it.isNotEmpty() }
            val whenKo = if (daily) "매일 ${koTime(at.toLocalTime())}" else koDate(at)
            val whenEn = if (daily) "every day at ${at.format(CLOCK_ONLY)}" else "on ${at.format(PRETTY)}"
            if (korean) "${whenKo}에 " + (why?.let { "\"$it\" 알려주려고 " } ?: "") + "전화할까?"
            else "Should I call you $whenEn" + (why?.let { " about \"$it\"" } ?: "") + "?"
        }
        is Cancel -> if (korean) "${koDate(event.start)} \"${event.title}\" 취소할까?"
        else "Should I cancel \"${event.title}\" on ${event.start.format(PRETTY)}?"
        is Move -> if (korean) "\"${event.title}\" ${koDate(event.start)}에서 ${koDate(to)}(으)로 옮길까?"
        else "Should I move \"${event.title}\" from ${event.start.format(PRETTY)} to ${to.format(PRETTY)}?"
        is Timer -> if (korean) "${duration(seconds, true)} 타이머 시작할까?" else "Should I start a timer for ${duration(seconds, false)}?"
    }
}

private fun duration(seconds: Int, korean: Boolean) = listOfNotNull(
    (seconds / 3600).takeIf { it > 0 }?.let { if (korean) "${it}시간" else "$it h" },
    (seconds % 3600 / 60).takeIf { it > 0 }?.let { if (korean) "${it}분" else "$it min" },
    (seconds % 60).takeIf { it > 0 }?.let { if (korean) "${it}초" else "$it sec" },
).joinToString(" ")

private val CLOCK_ONLY = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val PRETTY = DateTimeFormatter.ofPattern("EEE d MMM 'at' h:mm a", Locale.US)
/** Makes the changes the person has confirmed. */
class DeviceTools(private val context: Context) {
    /** Runs a confirmed action and returns what to tell the person. */
    fun perform(action: Action, korean: Boolean = false): String = runCatching {
        when (action) {
            is Action.Event -> insert(action, korean)
            is Action.Alarm -> call(action, korean)
            is Action.Cancel -> cancel(action.event, korean)
            is Action.Move -> move(action, korean)
            is Action.Timer -> clock(
                korean,
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, action.seconds)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, action.label),
            )
        }
    }.getOrElse { if (korean) "안 됐어: ${it.message}" else "That didn't work: ${it.message}" }

    private fun row(id: Long) = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)

    private fun cancel(event: Event, korean: Boolean): String =
        if (context.contentResolver.delete(row(event.id), null, null) > 0) {
            if (korean) "됐어. 취소했어." else "Done. I cancelled it."
        } else if (korean) "그 일정은 못 지웠어." else "I couldn't remove that one."

    private fun move(a: Action.Move, korean: Boolean): String {
        val from = a.to.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val length = Duration.between(a.event.start, a.event.end).toMillis()
        val values = ContentValues().apply {
            put(CalendarContract.Events.DTSTART, from)
            put(CalendarContract.Events.DTEND, from + length)
        }
        return if (context.contentResolver.update(row(a.event.id), values, null, null) > 0) {
            if (korean) "됐어. 옮겼어." else "Done. I moved it."
        } else if (korean) "그 일정은 못 옮겼어." else "I couldn't move that one."
    }

    private fun call(a: Action.Alarm, korean: Boolean): String {
        val calls = Calls(context)
        if (!Manager(context).canNotify()) {
            return if (korean) "알림 권한이 없어서 전화를 못 해. 설정에서 알림을 허용해 줘." else "I can't ring without notification permission. Allow it in Settings."
        }
        calls.book(a.at, a.about, korean, a.daily)
        val warning = if (calls.canFillScreen()) "" else
            if (korean) "\n전체 화면 알림을 허용해야 잠금 화면에 떠." else "\nAllow full screen notifications so the call shows on your lock screen."
        return (if (korean) "알겠어, 전화할게." else "Okay, I'll call you.") + warning
    }

    private fun clock(korean: Boolean, intent: Intent): String {
        context.startActivity(intent.putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return if (korean) "됐어. 시계 앱에 넣었어." else "Done. It's in your Clock app."
    }

    private fun insert(e: Action.Event, korean: Boolean): String {
        if (!context.canReadCalendar()) return if (korean) "먼저 캘린더 권한을 허용해 줘." else "Allow calendar access first."
        val cal = CalendarContract.Calendars.CONTENT_URI
        val columns = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
        val writable = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}" +
            " AND ${CalendarContract.Calendars.VISIBLE} = 1"
        val (id, name) = context.contentResolver
            .query(cal, columns, writable, null, "${CalendarContract.Calendars.IS_PRIMARY} DESC")
            ?.use { if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null }
            ?: return if (korean) "쓸 수 있는 캘린더가 없어." else "No writable calendar found on this phone."
        val from = e.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, id)
            put(CalendarContract.Events.TITLE, e.title)
            put(CalendarContract.Events.DTSTART, from)
            put(CalendarContract.Events.DTEND, from + e.minutes * 60_000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }
        context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) ?: return if (korean) "캘린더에 저장이 안 됐어." else "The calendar refused the event."
        return if (korean) "됐어. $name 캘린더에 넣었어." else "Done. I added it to your $name calendar."
    }
}
