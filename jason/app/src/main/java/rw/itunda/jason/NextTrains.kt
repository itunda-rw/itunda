package rw.itunda.jason

import android.content.Context
import android.text.TextUtils
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/** For the tests: turns the last station card to its first and last trains. */
internal var showEnds: (() -> Unit)? = null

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
        val timetable = Timetable.of(context.applicationContext) ?: return@thread
        val coming = timetable.departures(station, now)
        val ends = timetable.firstLast(station, now)
        box.post {
            val clock = DateTimeFormatter.ofPattern("H:mm")
            fun wait(minutes: Int) = when {
                minutes == 0 -> "곧"
                minutes < 60 -> "${minutes}분"
                else -> now.plusMinutes(minutes.toLong()).format(clock)
            }
            fun row(way: String, times: String) {
                val row = LinearLayout(context).apply { setPadding(0, looks.dp(3), 0, looks.dp(3)) }
                val name = text(way, looks.faint, 12f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
                row.addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(6) })
                row.addView(text(times, looks.text, 13f))
                box.addView(row)
            }
            // The next trains, or with a tap the day's first and last, in the same space.
            fun fill(wholeDay: Boolean) {
                box.removeAllViews()
                // One row a direction, so that the card stays short enough for its buttons.
                if (wholeDay) ends.take(6).forEach {
                    row("${Timetable.label(it.line)} ${it.toward} 방면", "첫차 ${it.first.format(clock)}  ·  막차 ${it.last.format(clock)}")
                } else coming.groupBy { it.line to it.toward }.entries.take(6).forEach { (way, trains) ->
                    row("${Timetable.label(way.first)} ${way.second} 방면", trains.joinToString("  ·  ") { "${it.last}${if (it.express) " 급행" else ""} ${wait(it.time)}" })
                }
                if (ends.isEmpty()) return
                val turn = text(if (wholeDay) "다음 열차 보기 ›" else "첫차·막차 보기 ›", looks.accent, 12f)
                turn.setPadding(0, looks.dp(4), 0, looks.dp(2))
                turn.setOnClickListener { fill(!wholeDay) }
                box.addView(turn)
                box.addView(text("시간표 기준 · 지연은 몰라", looks.faint, 11f))
                showEnds = { fill(true) }
            }
            fill(false)
        }
    }
    return box
}
