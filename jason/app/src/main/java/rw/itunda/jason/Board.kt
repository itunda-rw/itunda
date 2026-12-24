package rw.itunda.jason

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private val HOUR = DateTimeFormatter.ofPattern("H:mm", Locale.US)
private val HEADING = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

/** What screen mode draws: one day as a timeline, the to-dos and what Jason knows. */
fun board(day: LocalDate, now: LocalDateTime, events: List<Event>, tasks: List<String>, facts: List<String>): JSONObject {
    val rows = JSONArray()
    events.filter { it.start.toLocalDate() == day }.sortedBy { it.start }.forEach {
        rows.put(
            JSONObject().put("time", if (it.allDay) "All day" else it.start.format(HOUR)).put("title", it.title)
                .put("place", it.place.orEmpty()).put("past", !it.allDay && it.end <= now),
        )
    }
    val title = when (day) {
        now.toLocalDate() -> "Today"
        now.toLocalDate().plusDays(1) -> "Tomorrow"
        else -> day.format(HEADING)
    }
    return JSONObject().put("title", title).put("date", day.format(HEADING)).put("events", rows)
        .put("tasks", JSONArray(tasks.take(6))).put("facts", JSONArray(facts.takeLast(4)))
}
