package rw.itunda.jason

import java.time.Duration
import java.time.LocalDateTime

/*
 * Asking how an appointment went, without being asked to. Kept rare, so that it stays welcome.
 */

private const val PER_DAY = 2

private fun Event.checkInKey() = "${start.toLocalDate()} $start $title after"

/** The appointment to ask about now, with the key that marks it as asked. Null when there is none. */
fun checkInDue(now: LocalDateTime, events: List<Event>, shown: Set<String>): Pair<Event, String>? {
    if (now.hour !in 9..21) return null
    if (shown.count { it.startsWith(now.toLocalDate().toString()) && it.endsWith(" after") } >= PER_DAY) return null
    val event = events.filter {
        // Daily routines and all-day entries are not news.
        !it.allDay && !it.repeats && Duration.between(it.start, it.end).toHours() < 8 &&
            it.end <= now.minusMinutes(10) && it.end > now.minusHours(3) && it.checkInKey() !in shown
    }.maxByOrNull { it.end } ?: return null
    return event to event.checkInKey()
}

fun checkInText(title: String, korean: Boolean): String = if (korean) "$title 어땠어?" else "How did $title go?"
