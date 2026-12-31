package rw.itunda.maps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.TextView

/** The colours of the buttons and cards that float on the map, light or dark to match it. */
class MapLooks(private val context: Context, val dark: Boolean) {
    val card = if (dark) 0xFF201E2E.toInt() else 0xFFFFFFFF.toInt()
    val text = if (dark) 0xFFF9F8FF.toInt() else 0xFF1F1D29.toInt()
    val faint = if (dark) 0xFFA5A1BD.toInt() else 0xFF6F6C7A.toInt()
    val soft = if (dark) 0xFF2E2B42.toInt() else 0xFFF0EEF7.toInt()
    val accent = 0xFF8F89FF.toInt()
    val onAccent = 0xFF1B1730.toInt()

    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radius: Int = 18) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color) }

    /** A tappable piece of text on a rounded card that casts a shadow. */
    fun pill(words: String, size: Float = 14f, fill: Int = card, ink: Int = text) = TextView(context).apply {
        this.text = words
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(ink)
        setPadding(dp(14), dp(9), dp(14), dp(9))
        background = rounded(fill)
        elevation = dp(3).toFloat()
    }

    /** A small mark for one of many places. */
    fun dot(): Bitmap {
        val side = dp(16)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        canvas.drawCircle(side / 2f, side / 2f, side / 2f, paint)
        paint.color = accent
        canvas.drawCircle(side / 2f, side / 2f, side * 0.34f, paint)
        return bitmap
    }

    /** A map pin in itunda's indigo, drawn here so that no picture has to be shipped. */
    fun pin(): Bitmap = drop(accent)

    /**
     * A pin, or with [words] a labelled flag for the start and end of a way. The map centres a marker's picture on
     * its point, so the lower half is left empty to put the tip exactly there.
     */
    fun drop(fill: Int, words: String = ""): Bitmap {
        val w = dp(30).toFloat()
        val h = dp(40).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(13).toFloat(); isFakeBoldText = true }
        val label = if (words.isEmpty()) 0f else paint.measureText(words) + dp(16)
        val wide = maxOf(w, label)
        val top = if (words.isEmpty()) 0f else dp(24).toFloat()
        val bitmap = Bitmap.createBitmap(wide.toInt(), ((h + top) * 2).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        paint.color = fill
        if (words.isNotEmpty()) {
            canvas.drawRoundRect((wide - label) / 2, 0f, (wide + label) / 2, dp(20).toFloat(), dp(10).toFloat(), dp(10).toFloat(), paint)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawText(words, (wide - label) / 2 + dp(8), dp(15).toFloat(), paint)
            paint.color = fill
        }
        canvas.translate((wide - w) / 2, top)
        val drop = Path().apply {
            moveTo(w / 2, h)
            cubicTo(w * 0.05f, h * 0.55f, 0f, h * 0.45f, 0f, w / 2)
            arcTo(0f, 0f, w, w, 180f, 180f, false)
            cubicTo(w, h * 0.45f, w * 0.95f, h * 0.55f, w / 2, h)
            close()
        }
        canvas.drawPath(drop, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(w / 2, w / 2, w * 0.18f, paint)
        return bitmap
    }
}
