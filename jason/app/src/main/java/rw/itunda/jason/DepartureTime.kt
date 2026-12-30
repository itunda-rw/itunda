package rw.itunda.jason

import android.app.TimePickerDialog
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** A clock time means the next time the clock shows it: earlier than now is tomorrow. */
fun nextTime(hour: Int, minute: Int, now: LocalDateTime): LocalDateTime {
    val today = now.toLocalDate().atTime(hour, minute)
    return if (today.isBefore(now.truncatedTo(ChronoUnit.MINUTES))) today.plusDays(1) else today
}

fun departureWords(time: LocalDateTime?, now: LocalDateTime, arriving: Boolean = false): String {
    if (time == null) return "지금 출발"
    val day = if (time.toLocalDate() == now.toLocalDate()) "오늘" else "내일"
    return "$day ${time.format(DateTimeFormatter.ofPattern("HH:mm"))} ${if (arriving) "도착" else "출발"}"
}

/**
 * The latest moment to set out, not before [now], that still gets there by [by], where a way set out on at a
 * moment takes [seconds] then (waiting included), or is not there at all. Null if even leaving now is late.
 */
fun latestStart(by: LocalDateTime, now: LocalDateTime, seconds: (LocalDateTime) -> Double?): LocalDateTime? {
    var at = maxOf(now, by.minusHours(1))
    var best: LocalDateTime? = null
    for (round in 0 until 8) {
        val took = seconds(at)?.toLong()
        // Nothing running then: try half an hour earlier.
        val slack = if (took == null) -1800L else ChronoUnit.SECONDS.between(at.plusSeconds(took), by)
        if (slack >= 0) {
            if (best == null || at > best) best = at
            if (slack < 120) break
        }
        val next = maxOf(now, if (slack >= 0) at.plusSeconds(slack) else at.plusSeconds(slack - 60))
        if (next == at) break
        at = next
    }
    return best
}

/**
 * "지금 출발 ⌄" above the ways there: tap to pick when to set out, or "도착 시간" for when to be there.
 * [set] gets the time, null for now, and whether it is the arrival.
 */
fun departureRow(context: Context, looks: MapLooks, time: LocalDateTime?, arriving: Boolean, set: (LocalDateTime?, Boolean) -> Unit): View {
    fun chip(words: String, tap: () -> Unit) = looks.pill(words, 13f, looks.soft).apply { elevation = 0f; setOnClickListener { tap() } }
    fun pick(arrival: Boolean) {
        val shown = time ?: LocalDateTime.now().plusHours(if (arrival) 1 else 0)
        val picked = TimePickerDialog.OnTimeSetListener { _, hour, minute -> set(nextTime(hour, minute, LocalDateTime.now()), arrival) }
        TimePickerDialog(context, picked, shown.hour, shown.minute, true).show()
    }
    val row = LinearLayout(context)
    fun add(view: View) = row.addView(view, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
    add(chip("${departureWords(time, LocalDateTime.now(), arriving)}  ⌄") { pick(arriving) })
    add(chip(if (arriving) "출발 시간" else "도착 시간") { pick(!arriving) })
    if (time != null) add(chip("지금으로") { set(null, false) })
    return row
}
