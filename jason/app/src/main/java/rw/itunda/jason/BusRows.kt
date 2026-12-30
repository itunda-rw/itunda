package rw.itunda.jason

import android.content.Context
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60 % 24, minute % 60)

private fun hoursWords(called: Calling): String {
    if (!called.known) return "운행 시간 정보 없음"
    val span = called.span ?: return "오늘은 안 다녀"
    val every = if (span.every > 0) "배차 ${span.every}분" else "하루 몇 번"
    return "$every  ·  첫차 ${clock(span.first)}  ·  막차 ${clock(span.last)}"
}

/** Every number at a stop, one to a row with its interval and first and last bus; tapping draws where it goes. */
fun busRows(context: Context, looks: MapLooks, calling: List<Calling>, tap: (Ride) -> Unit): ScrollView {
    val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    for (called in calling) {
        val ride = called.ride
        fun text(words: String, size: Float, colour: Int) = TextView(context).apply { text = words; textSize = size; setTextColor(colour) }
        val row = LinearLayout(context).apply { setPadding(0, looks.dp(7), 0, looks.dp(7)) }
        val colour = if (called.running) lineColour(ride) else looks.faint
        row.addView(text(ride.line, 16f, colour).apply { paint.isFakeBoldText = true }, LinearLayout.LayoutParams(looks.dp(78), -2))
        val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val gone = if (called.running) "" else "  (지금은 안 다녀)"
        words.addView(text("${ride.stops.last().name} 방면$gone", 14f, if (called.running) looks.text else looks.faint))
        words.addView(text(hoursWords(called), 12f, looks.faint))
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        row.setOnClickListener { tap(ride) }
        rows.addView(row)
    }
    return object : ScrollView(context) {
        // A big stop has dozens of numbers: the card stays short and the list scrolls.
        override fun onMeasure(width: Int, height: Int) =
            super.onMeasure(width, MeasureSpec.makeMeasureSpec(looks.dp(220), MeasureSpec.AT_MOST))
    }.apply { addView(rows) }
}
