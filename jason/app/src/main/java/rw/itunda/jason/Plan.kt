package rw.itunda.jason

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The manager's timing and wording. Plain code on purpose: reminders must not depend on a
 * small language model getting a date right.
 */

data class Event(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val allDay: Boolean = false,
    val place: String? = null,
    val id: Long = 0,
    /** One of a repeating series, which is left to the calendar app. */
    val repeats: Boolean = false,
)

data class Prefs(
    val morning: LocalTime = LocalTime.of(7, 0),
    val evening: LocalTime = LocalTime.of(22, 0),
    /** Time needed to get ready and travel, before an event starts. */
    val leadMinutes: Int = 60,
    /** Time needed to get ready, for places whose travel time is known. */
    val readyMinutes: Int = 30,
)

sealed class Nudge(val at: LocalDateTime, val key: String) {
    class Morning(at: LocalDateTime) : Nudge(at, "${at.toLocalDate()} morning")
    class Evening(at: LocalDateTime) : Nudge(at, "${at.toLocalDate()} evening")
    class Before(at: LocalDateTime, val event: Event) : Nudge(at, "${event.start.toLocalDate()} ${event.start} ${event.title}")
    class Leave(at: LocalDateTime, val event: Event) : Nudge(at, "${event.start.toLocalDate()} ${event.start} ${event.title} leave")
}

private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** A briefing that is more than this late is old news and is dropped. */
private val LATEST = Duration.ofHours(3)

/** [travel] is the minutes it takes to get to an event, when that is known. */
typealias Travel = (Event) -> Int?

private val UNKNOWN: Travel = { null }

/** When to start getting ready. */
fun readyAt(event: Event, prefs: Prefs, travel: Int?): LocalDateTime =
    event.start.minusMinutes((travel?.plus(prefs.readyMinutes) ?: prefs.leadMinutes).toLong())

private fun nudges(now: LocalDateTime, events: List<Event>, prefs: Prefs, travel: Travel): List<Nudge> {
    val days = listOf(-1L, 0L, 1L).map { now.toLocalDate().plusDays(it) }
    val timed = events.filter { !it.allDay }
    return days.map { Nudge.Morning(it.atTime(prefs.morning)) } +
        days.map { Nudge.Evening(it.atTime(prefs.evening)) } +
        timed.map { Nudge.Before(readyAt(it, prefs, travel(it)), it) } +
        timed.mapNotNull { e -> travel(e)?.let { Nudge.Leave(e.start.minusMinutes(it.toLong()), e) } }
}

/** What should be shown now and has not been shown yet. */
fun dueNudges(now: LocalDateTime, events: List<Event>, prefs: Prefs, shown: Set<String>, travel: Travel = UNKNOWN): List<Nudge> =
    nudges(now, events, prefs, travel).filter {
        !it.at.isAfter(now) && it.key !in shown && when (it) {
            // Once it is time to leave, "get ready" is too late to say.
            is Nudge.Before -> now.isBefore(it.event.start.minusMinutes((travel(it.event) ?: 0).toLong()))
            is Nudge.Leave -> now.isBefore(it.event.start)
            else -> Duration.between(it.at, now) < LATEST
        }
    }

/** When to wake up next. Never more than 30 minutes away, so calendar edits are picked up. */
fun nextWake(now: LocalDateTime, events: List<Event>, prefs: Prefs, travel: Travel = UNKNOWN): LocalDateTime {
    val cap = now.plusMinutes(30)
    return nudges(now, events, prefs, travel).map { it.at }.filter { it.isAfter(now) && it.isBefore(cap) }.minOrNull() ?: cap
}

/** Pairs of timed events that overlap. */
fun conflicts(events: List<Event>): List<Pair<Event, Event>> {
    val timed = events.filter { !it.allDay }.sortedBy { it.start }
    return timed.flatMapIndexed { i, first ->
        timed.drop(i + 1).takeWhile { it.start.isBefore(first.end) }.map { first to it }
    }
}

fun Event.line(): String =
    (if (allDay) "All day" else start.format(TIME)) + ": $title" + (place?.takeIf { it.isNotBlank() }?.let { " at $it" } ?: "")

private fun eventsOn(day: LocalDate, events: List<Event>) =
    events.filter { it.start.toLocalDate() == day }.sortedBy { it.start }

private fun things(count: Int) = if (count == 1) "one thing" else "$count things"

private fun StringBuilder.conflictLines(events: List<Event>) =
    conflicts(events).forEach { (a, b) -> appendLine("Careful: ${a.title} and ${b.title} are at the same time.") }

fun morningBrief(
    day: LocalDate, events: List<Event>, tasks: List<String>, prefs: Prefs,
    travel: Travel = UNKNOWN, note: (Event) -> String = { "" },
): String = buildString {
    val today = eventsOn(day, events)
    if (today.isEmpty()) appendLine("Your calendar is free today.")
    else {
        appendLine("You have ${things(today.size)} today.")
        today.forEach { appendLine(it.line() + note(it)) }
        today.firstOrNull { !it.allDay }?.let {
            appendLine("Start getting ready at ${readyAt(it, prefs, travel(it)).format(TIME)}.")
        }
    }
    conflictLines(today)
    if (tasks.isNotEmpty()) appendLine("Don't forget: ${tasks.take(5).joinToString(", ")}.")
}.trim()

fun eveningBrief(
    day: LocalDate, events: List<Event>, tasks: List<String>, prefs: Prefs,
    travel: Travel = UNKNOWN, note: (Event) -> String = { "" },
): String = buildString {
    val tomorrow = eventsOn(day.plusDays(1), events)
    if (tomorrow.isEmpty()) appendLine("You're free tomorrow.")
    else {
        appendLine("You have ${things(tomorrow.size)} tomorrow.")
        tomorrow.forEach { appendLine(it.line() + note(it)) }
    }
    tomorrow.firstOrNull { !it.allDay }?.let {
        appendLine("Start getting ready at ${readyAt(it, prefs, travel(it)).format(TIME)}.")
    }
    conflictLines(tomorrow)
    if (tasks.isNotEmpty()) appendLine("Still to do: ${tasks.take(5).joinToString(", ")}. Did you finish any?")
}.trim()

fun clockText(time: LocalTime): String = time.format(TIME)

private fun minutesUntil(now: LocalDateTime, event: Event) = (Duration.between(now, event.start).seconds + 59) / 60

fun beforeText(now: LocalDateTime, event: Event, travel: Int? = null, items: List<String> = emptyList()): String =
    "${event.title} is in ${minutesUntil(now, event)} minutes, at ${event.start.format(TIME)}. Time to get ready." +
        (travel?.let { " Leave at ${event.start.minusMinutes(it.toLong()).format(TIME)}." } ?: "") +
        (event.place?.takeIf { it.isNotBlank() }?.let { " It's at $it." } ?: "") +
        (if (items.isEmpty()) "" else " Bring ${items.joinToString(", ")}.")

fun leaveText(now: LocalDateTime, event: Event, items: List<String>): String =
    "Time to leave. ${event.title} is in ${minutesUntil(now, event)} minutes, at ${event.start.format(TIME)}." +
        (if (items.isEmpty()) "" else " Did you take ${items.joinToString(", ")}?")
