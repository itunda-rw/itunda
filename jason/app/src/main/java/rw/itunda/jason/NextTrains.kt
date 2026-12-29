package rw.itunda.jason

import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/** A station card's next trains in each direction, from the timetable. Empty for stations it does not know. */
fun nextTrains(context: Context, looks: MapLooks, station: String): LinearLayout {
    val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun text(words: String, color: Int, size: Float) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
    }
    thread {
        val now = LocalDateTime.now()
        val coming = Timetable.of(context.applicationContext)?.departures(station, now).orEmpty()
        box.post {
            val clock = DateTimeFormatter.ofPattern("H:mm")
            fun wait(minutes: Int) = when {
                minutes == 0 -> "곧"
                minutes < 60 -> "${minutes}분"
                else -> now.plusMinutes(minutes.toLong()).format(clock)
            }
            // One row a direction, so that the card stays short enough for its buttons.
            coming.groupBy { it.line to it.toward }.entries.take(6).forEach { (way, trains) ->
                val row = LinearLayout(context).apply { setPadding(0, looks.dp(3), 0, looks.dp(3)) }
                row.addView(text("${Timetable.label(way.first)} ${way.second} 방면", looks.faint, 12f), LinearLayout.LayoutParams(0, -2, 1f))
                val next = trains.joinToString("  ·  ") { "${it.last}${if (it.express) " 급행" else ""} ${wait(it.time)}" }
                row.addView(text(next, looks.text, 13f))
                box.addView(row)
            }
            if (coming.isNotEmpty()) box.addView(text("시간표 기준 · 지연은 몰라", looks.faint, 11f))
        }
    }
    return box
}
