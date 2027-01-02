package rw.itunda.maps

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The way written out as Korean map apps do it: an arrow for each turn, what to do, and how far to go after it.
 * Touching a step shows that corner on the map.
 */
class StepList(private val activity: Activity, private val looks: MapLooks, private val look: (Double, Double) -> Unit) {
    private fun text(words: CharSequence, size: Float, color: Int = looks.text) = TextView(activity).apply {
        text = words
        textSize = size
        setTextColor(color)
    }

    fun of(way: Way, from: String, to: String): ScrollView {
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun row(mark: View, what: String, under: String, lat: Double, lon: Double) {
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = looks.dp(60)
                setPadding(0, looks.dp(8), 0, looks.dp(8))
                setOnClickListener { look(lat, lon) }
            }
            val circle = FrameLayout(activity).apply {
                background = looks.rounded(looks.soft, 20)
                addView(mark, FrameLayout.LayoutParams(looks.dp(26), looks.dp(26), Gravity.CENTER))
            }
            row.addView(circle, LinearLayout.LayoutParams(looks.dp(40), looks.dp(40)).apply { marginEnd = looks.dp(12) })
            val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            words.addView(text(what.replaceFirstChar { it.uppercase() }, 15f))
            if (under.isNotEmpty()) words.addView(text(under, 13f, looks.faint))
            row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
            rows.addView(row)
            rows.addView(View(activity).apply { setBackgroundColor(looks.soft) }, LinearLayout.LayoutParams(-1, looks.dp(1)).apply { marginStart = looks.dp(52) })
        }
        fun arrow(turn: Turn) = TurnArrow(activity, looks.accent).also { it.show(turn) }
        fun end(sign: String) = text(sign, 16f, looks.accent).apply { gravity = Gravity.CENTER }
        fun go(meters: Double) = t("Go ${distance(meters)}", "Komeza ${distance(meters)}")

        val line = way.line
        val first = way.turns.firstOrNull()?.at ?: way.meters
        row(end("●"), t("Start from ${from.replace("Your location", "your location")}", "Tangirira $from"), go(first), line[0], line[1])
        way.turns.forEachIndexed { i, turn ->
            val next = way.turns.getOrNull(i + 1)?.at ?: way.meters
            row(arrow(turn), turnWords(turn, Lang.rw).sentence(), go(next - turn.at), turn.lat, turn.lon)
        }
        row(end("◎"), t("Arrive at $to", "Uhageze: $to"), "", line[line.size - 2], line[line.size - 1])
        return ScrollView(activity).apply { addView(rows) }
    }
}
