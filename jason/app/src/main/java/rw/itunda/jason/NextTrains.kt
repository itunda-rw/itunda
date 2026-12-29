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
    fun line(text: String, color: Int, size: Float, top: Int = 0) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setPadding(0, looks.dp(top), 0, looks.dp(2))
        box.addView(this)
    }
    thread {
        val now = LocalDateTime.now()
        val coming = Timetable.of(context.applicationContext)?.departures(station, now).orEmpty()
        box.post {
            val clock = DateTimeFormatter.ofPattern("H:mm")
            coming.groupBy { it.line to it.toward }.entries.take(6).forEach { (way, trains) ->
                line("${Timetable.label(way.first)} · ${way.second} 방면", looks.faint, 12f, 6)
                line(
                    trains.joinToString("     ") {
                        val minutes = if (it.time == 0) "곧" else if (it.time < 60) "${it.time}분 후" else ""
                        "${now.plusMinutes(it.time.toLong()).format(clock)} ${it.last}행${if (it.express) " 급행" else ""}  $minutes".trim()
                    },
                    looks.text, 14f,
                )
            }
            if (coming.isNotEmpty()) line("시간표 기준 · 지연은 몰라", looks.faint, 11f, 4)
        }
    }
    return box
}
