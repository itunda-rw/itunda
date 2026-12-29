package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.text.SpannableString
import android.text.style.ReplacementSpan

/**
 * itunda's own icons and faces, shipped as small pictures in assets/art. "line-" ones are white shapes
 * that take whatever colour they are drawn in; "face-" and the rest keep their own.
 */
object Art {
    private val cache = HashMap<String, Bitmap>()

    fun bitmap(context: Context, name: String): Bitmap = synchronized(cache) {
        cache.getOrPut(name) { context.assets.open("art/$name.webp").use { BitmapFactory.decodeStream(it) } }
    }

    /** [words] with a picture in front. A line icon is [tint]ed, or else follows the colour of the words. */
    fun lead(context: Context, name: String, words: CharSequence, size: Int = 18, tint: Int? = null): CharSequence {
        val pixels = (size * context.resources.displayMetrics.scaledDensity).toInt()
        val gap = if (words.isEmpty()) "" else " "
        val out = SpannableString(android.text.TextUtils.concat("\u25A1", gap, words))
        out.setSpan(Picture(bitmap(context, name), pixels, name.startsWith("line-"), tint), 0, 1, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
        return out
    }

    /** A picture sitting in the middle of a line of text. */
    private class Picture(private val picture: Bitmap, private val size: Int, private val line: Boolean, private val tint: Int?) : ReplacementSpan() {
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            if (fm != null) {
                paint.getFontMetricsInt(fm)
                val more = (size - (fm.descent - fm.ascent)) / 2
                if (more > 0) { fm.ascent -= more; fm.descent += more; fm.top = fm.ascent; fm.bottom = fm.descent }
            }
            return size
        }

        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val metrics = paint.fontMetrics
            val middle = y + (metrics.ascent + metrics.descent) / 2
            val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (line) brush.colorFilter = PorterDuffColorFilter(tint ?: paint.color, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(picture, null, RectF(x, middle - size / 2f, x + size, middle + size / 2f), brush)
        }
    }
}
