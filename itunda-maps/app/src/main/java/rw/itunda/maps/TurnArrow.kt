package rw.itunda.maps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** The big arrow beside the next turn. Null means carry straight on. */
class TurnArrow(context: Context, private val color: Int) : View(context) {
    var turn: Turning? = null
        set(value) {
            field = value
            invalidate()
        }

    private var exit = 0
    private var bend = 0f

    /** The arrow for a whole turn: at a roundabout, pointing the way one leaves it. */
    fun show(of: Turn?) {
        exit = of?.exit ?: 0
        bend = of?.let { (it.after - it.before).toFloat() } ?: 0f
        turn = of?.kind
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) / 48f
        canvas.scale(s, s)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = this@TurnArrow.color
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // Drawn turning right (or straight on), and mirrored for the left.
        if (turn == Turning.Left || turn == Turning.BackLeft) canvas.scale(-1f, 1f, 24f, 24f)
        val stem = Path()
        val head = Path()
        when (turn) {
            null -> {
                stem.moveTo(24f, 42f); stem.lineTo(24f, 9f)
                head.moveTo(14f, 18f); head.lineTo(24f, 8f); head.lineTo(34f, 18f)
            }
            Turning.Left, Turning.Right -> {
                stem.moveTo(14f, 42f); stem.lineTo(14f, 24f); stem.quadTo(14f, 16f, 22f, 16f); stem.lineTo(37f, 16f)
                head.moveTo(29f, 7f); head.lineTo(39f, 16f); head.lineTo(29f, 25f)
            }
            Turning.BackLeft, Turning.BackRight -> {
                stem.moveTo(14f, 42f); stem.lineTo(14f, 10f); stem.lineTo(33f, 29f)
                head.moveTo(34f, 17f); head.lineTo(34f, 30f); head.lineTo(21f, 30f)
            }
            Turning.Roundabout -> {
                stem.moveTo(24f, 47f); stem.lineTo(24f, 38f)
                stem.addCircle(24f, 27f, 11f, Path.Direction.CW)
            }
            Turning.Around -> {
                stem.moveTo(34f, 42f); stem.lineTo(34f, 20f); stem.cubicTo(34f, 6f, 14f, 6f, 14f, 20f); stem.lineTo(14f, 32f)
                head.moveTo(6f, 25f); head.lineTo(14f, 34f); head.lineTo(22f, 25f)
            }
        }
        canvas.drawPath(stem, paint)
        canvas.drawPath(head, paint)
        if (turn == Turning.Roundabout) out(canvas, paint)
    }

    private fun out(canvas: Canvas, paint: Paint) {
        canvas.save()
        canvas.rotate(bend, 24f, 27f)
        val arrow = Path().apply {
            moveTo(24f, 16f); lineTo(24f, 3f)
            moveTo(15f, 11f); lineTo(24f, 2f); lineTo(33f, 11f)
        }
        // Leaving the way one came in would lie on top of the way in.
        if (kotlin.math.abs(((bend % 360) + 540) % 360 - 180) < 150) canvas.drawPath(arrow, paint)
        canvas.restore()
        if (exit > 0) {
            paint.style = Paint.Style.FILL
            paint.textSize = 16f
            paint.textAlign = Paint.Align.CENTER
            paint.isFakeBoldText = true
            canvas.drawText("$exit", 24f, 32.5f, paint)
        }
    }
}
