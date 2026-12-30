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

fun departureWords(leaving: LocalDateTime?, now: LocalDateTime): String {
    if (leaving == null) return "지금 출발"
    val day = if (leaving.toLocalDate() == now.toLocalDate()) "오늘" else "내일"
    return "$day ${leaving.format(DateTimeFormatter.ofPattern("HH:mm"))} 출발"
}

/** "지금 출발 ⌄" above the ways there: tap to pick another time, or go back to now. */
fun departureRow(context: Context, looks: MapLooks, leaving: LocalDateTime?, set: (LocalDateTime?) -> Unit): View {
    fun chip(words: String, tap: () -> Unit) = looks.pill(words, 13f, looks.soft).apply { elevation = 0f; setOnClickListener { tap() } }
    val row = LinearLayout(context)
    row.addView(
        chip("${departureWords(leaving, LocalDateTime.now())}  ⌄") {
            val shown = leaving ?: LocalDateTime.now()
            val picked = TimePickerDialog.OnTimeSetListener { _, hour, minute -> set(nextTime(hour, minute, LocalDateTime.now())) }
            TimePickerDialog(context, picked, shown.hour, shown.minute, true).show()
        },
    )
    if (leaving != null) {
        row.addView(chip("지금으로") { set(null) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = looks.dp(8) })
    }
    return row
}
