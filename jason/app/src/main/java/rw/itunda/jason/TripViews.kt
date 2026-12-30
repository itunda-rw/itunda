package rw.itunda.jason

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuff
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

internal fun minutes(seconds: Double) = "${kotlin.math.max(1, kotlin.math.round(seconds / 60).toInt())}분"

internal fun lineColour(ride: Ride) = runCatching { Color.parseColor(ride.colour) }.getOrDefault(Color.GRAY)

/** The whole journey as one bar, each train in its colour and as wide as it is long, with the line under it. */
class TripBar(context: Context, looks: MapLooks, trip: Trip) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        val bar = LinearLayout(context).apply { background = looks.rounded(looks.soft, 12) }
        val names = LinearLayout(context)
        val all = stretches(trip)
        val total = all.sumOf { it.seconds }.coerceAtLeast(1.0)
        for (part in all) {
            // Even a short leg has to be wide enough to read.
            val weight = (part.seconds / total).coerceAtLeast(0.13).toFloat()
            val ride = part.ride
            val piece = TextView(context).apply {
                text = minutes(part.seconds)
                textSize = 12f
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(if (ride == null) looks.faint else Color.WHITE)
                if (ride != null) background = looks.rounded(lineColour(ride), 12)
            }
            bar.addView(piece, LayoutParams(0, looks.dp(22), weight))
            val name = TextView(context).apply {
                text = ride?.said.orEmpty()
                textSize = 11f
                maxLines = 1
                paint.isFakeBoldText = true
                if (ride != null) setTextColor(lineColour(ride))
            }
            names.addView(name, LayoutParams(0, -2, weight))
        }
        addView(bar, LayoutParams(-1, -2))
        addView(names, LayoutParams(-1, -2).apply { topMargin = looks.dp(2) })
    }
}

/**
 * The line down the side of the steps: solid in a train's colour, dotted on foot. [mark] is the sign at
 * the top of this step, null for a step that only continues the one above.
 */
class Rail(context: Context, private val colour: Int, private val dotted: Boolean, private val mark: String?, private val ring: Int, private val face: Int) :
    View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val x = width / 2f
        val top = if (mark != null) 24 * d else 0f
        paint.style = Paint.Style.FILL
        paint.color = colour
        if (dotted) {
            var y = top + 6 * d
            while (y < height) {
                canvas.drawCircle(x, y, 2.5f * d, paint)
                y += 11 * d
            }
        } else {
            canvas.drawRect(x - 4 * d, top, x + 4 * d, height.toFloat(), paint)
        }
        val sign = mark ?: return
        paint.color = face
        canvas.drawCircle(x, 13 * d, 12 * d, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * d
        paint.color = ring
        canvas.drawCircle(x, 13 * d, 12 * d, paint)
        paint.style = Paint.Style.FILL
        // The train and the walker are itunda's pictures; other marks are a single letter.
        val art = when (sign) { "🚇" -> "transit"; "🚶" -> "line-mwalk"; else -> null }
        if (art != null) {
            val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (art.startsWith("line-")) brush.colorFilter = PorterDuffColorFilter(ring, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(Art.bitmap(context, art), null, RectF(x - 8 * d, 5 * d, x + 8 * d, 21 * d), brush)
            return
        }
        paint.textSize = 13 * d
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(sign, x, 13 * d - (paint.ascent() + paint.descent()) / 2, paint)
    }
}

/** A journey's legs at a glance: each line or number with where to board it, then where to get off. */
class BusLegs(context: Context, looks: MapLooks, trip: Trip) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        fun stop(ride: Ride, name: String) = if (ride.bus) name else "${name}역"
        trip.rides.forEach { row(looks, it.said, lineColour(it), "${stop(it, it.stops.first().name)}  ·  대기 약 ${minutes(it.wait)}") }
        row(looks, "하차", looks.faint, stop(trip.rides.last(), trip.rides.last().stops.last().name))
    }

    private fun row(looks: MapLooks, mark: String, colour: Int, words: String) {
        fun label(said: String, ink: Int) = TextView(context).apply { text = said; textSize = 14f; setTextColor(ink) }
        val row = LinearLayout(context)
        row.addView(label(mark, colour).apply { paint.isFakeBoldText = true }, LayoutParams(looks.dp(78), -2))
        row.addView(label(words, looks.text), LayoutParams(0, -2, 1f))
        addView(row, LayoutParams(-1, -2).apply { topMargin = looks.dp(5) })
    }
}
