package rw.itunda.jason

import java.time.LocalTime
import android.content.Context
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/* Finding the event someone means, and noticing when two would clash. Plain code, so it can be tested. */

/** "tomorrow", "dayafter" or a weekday name as a date. Null when no day was said. */
fun dateOf(day: String, today: LocalDate): LocalDate? = when (day) {
    "" -> null
    "today" -> today
    "tomorrow" -> today.plusDays(1)
    "dayafter" -> today.plusDays(2)
    else -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.valueOf(day.uppercase())))
}

private val FILLER = Regex("일정|약속|예약|스케줄|\\b(my|the|a|an|appointment|event)\\b|\\s")

private fun plainName(text: String) = text.lowercase().replace(FILLER, "")

/** The coming events that fit what was said, soonest first. No words means any event that day. */
fun findEvents(events: List<Event>, words: String, day: LocalDate?, now: LocalDateTime): List<Event> {
    val wanted = plainName(words)
    if (wanted.isEmpty() && day == null) return emptyList()
    return events.filter { event ->
        val name = plainName(event.title)
        event.end.isAfter(now) && (day == null || event.start.toLocalDate() == day) &&
            (wanted.isEmpty() || wanted in name || (name.length > 1 && name in wanted))
    }.sortedBy { it.start }
}

/** Timed events already sitting where a new or moved one would go. */
fun clashes(events: List<Event>, start: LocalDateTime, minutes: Int, except: Long = -1): List<Event> {
    val end = start.plusMinutes(minutes.toLong())
    return events.filter { !it.allDay && it.id != except && it.start.isBefore(end) && start.isBefore(it.end) }
}

/** What came of looking for the event someone wants moved or cancelled. */
sealed interface Found {
    data class One(val event: Event) : Found
    /** Something to tell them instead. */
    data class Reply(val text: String) : Found
    /** Nothing like it, so it was probably just talk. */
    data object Talk : Found
}

private val LISTED = DateTimeFormatter.ofPattern("EEE d MMM h:mm a", Locale.US)

fun lookUp(context: Context, words: String, day: String, korean: Boolean): Found {
    fun tr(en: String, ko: String) = Found.Reply(if (korean) ko else en)
    if (!context.canReadCalendar()) return tr("Allow calendar access for Jason first.", "먼저 캘린더 권한을 허용해 줘.")
    val now = LocalDateTime.now()
    val events = readEvents(context, now.toLocalDate().atStartOfDay(), now.plusDays(30))
    val found = findEvents(events, words, dateOf(day, now.toLocalDate()), now)
    val first = found.firstOrNull()
        ?: return if (day.isEmpty()) Found.Talk else tr("I couldn't find that on your calendar.", "캘린더에서 못 찾았어.")
    val unclear = found.any { it.title != first.title } || (day.isEmpty() && !first.repeats && found.size > 1)
    return when {
        unclear -> {
            val list = found.take(5).joinToString("\n") {
                if (korean) "${koDate(it.start)} ${it.title}" else "${it.start.format(LISTED)} ${it.title}"
            }
            tr("Which one? Say its name and day.\n$list", "어느 거야? 이름이랑 날짜를 말해줘.\n$list")
        }
        first.repeats || first.allDay -> tr(
            "That one repeats or lasts all day. Please change it in your calendar app.",
            "반복되거나 종일인 일정은 캘린더 앱에서 바꿔줘.",
        )
        else -> Found.One(first)
    }
}

/** A manager says so when the time is already taken. Empty when it is free. */
fun clashWarning(context: Context, action: Action, korean: Boolean): String {
    val (start, minutes, except) = when (action) {
        is Action.Event -> Triple(action.start, action.minutes, -1L)
        is Action.Move -> Triple(action.to, Duration.between(action.event.start, action.event.end).toMinutes().toInt(), action.event.id)
        else -> return ""
    }
    val day = start.toLocalDate().atStartOfDay()
    val other = clashes(readEvents(context, day, day.plusDays(1)), start, minutes, except).firstOrNull() ?: return ""
    return if (korean) "\n근데 그 시간에 \"${other.title}\" 있어." else "\nCareful, \"${other.title}\" is at that time."
}

/** The next time meant by a day word and a time. */
fun dateFor(day: String, time: LocalTime): LocalDateTime {
    val today = LocalDate.now()
    val date = when (day) {
        "today" -> today
        "tomorrow" -> today.plusDays(1)
        "dayafter" -> today.plusDays(2)
        "" -> if (time.isAfter(LocalTime.now())) today else today.plusDays(1)
        else -> today.with(TemporalAdjusters.next(DayOfWeek.valueOf(day.uppercase())))
    }
    return date.atTime(time)
}
