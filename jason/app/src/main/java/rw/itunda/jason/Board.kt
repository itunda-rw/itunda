package rw.itunda.jason

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private val HOUR = DateTimeFormatter.ofPattern("H:mm", Locale.US)
private val HEADING = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

/** The panels of screen mode, in the order they stand round the room. */
object Panel {
    const val NOW = 0
    const val TODAY = 1
    const val TOMORROW = 2
    const val TASKS = 3
    const val ABOUT = 4
}

private fun day(day: LocalDate, now: LocalDateTime, events: List<Event>): JSONArray {
    val rows = JSONArray()
    events.filter { it.start.toLocalDate() == day }.sortedBy { it.start }.forEach {
        rows.put(
            JSONObject().put("time", if (it.allDay) "All day" else it.start.format(HOUR)).put("title", it.title)
                .put("place", it.place.orEmpty()).put("past", !it.allDay && it.end <= now),
        )
    }
    return rows
}

/** What screen mode draws. [focus] is the panel to turn to, and [seq] changes each time it is asked. */
fun board(now: LocalDateTime, events: List<Event>, tasks: List<String>, facts: List<String>, focus: Int, seq: Int): JSONObject =
    JSONObject().put("time", now.format(HOUR)).put("date", now.format(HEADING))
        .put("today", day(now.toLocalDate(), now, events))
        .put("tomorrow", day(now.toLocalDate().plusDays(1), now, events))
        .put("tasks", JSONArray(tasks.take(8))).put("facts", JSONArray(facts.takeLast(8)))
        .put("focus", focus).put("seq", seq)
