package rw.itunda.jason

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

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
