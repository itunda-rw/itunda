package rw.itunda.maps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.maplibre.android.maps.Style

/**
 * The little round markers of shops and offices on the map: itunda's line icons in white on a coloured
 * circle. The names are the ones maps/style.py asks for.
 */
object PoiIcons {
    private val icons = listOf(
        Triple("poi-food", 0xFFF08A3C.toInt(), "line-food"),
        Triple("poi-cafe", 0xFFA9744F.toInt(), "line-coffee-cup"),
        Triple("poi-shop", 0xFF8B7CF6.toInt(), "line-bag"),
        Triple("poi-medical", 0xFFE8545B.toInt(), "line-clinic"),
        Triple("poi-pharmacy", 0xFF2FA57C.toInt(), "line-plus"),
        Triple("poi-bank", 0xFF3F86D8.toInt(), "line-bank"),
        Triple("poi-school", 0xFF5B78A8.toInt(), "line-school"),
        Triple("poi-sight", 0xFF2E9E5B.toInt(), "line-star"),
        Triple("poi-hotel", 0xFFC0568F.toInt(), "line-home"),
        Triple("poi-office", 0xFF77738A.toInt(), ""),
        Triple("poi-fuel", 0xFF5A6472.toInt(), "line-mcar"),
        Triple("poi-market", 0xFFD98A1F.toInt(), "line-bag"),
        Triple("poi-moto", 0xFF625FE6.toInt(), "line-pin"),
    )

    fun add(context: Context, style: Style, dark: Boolean) {
        val scale = context.resources.displayMetrics.density * 18f / 24f
        val side = (24 * scale).toInt()
        for ((name, color, art) in icons) {
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap).apply { scale(scale, scale) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.color = if (dark) 0xFF13121B.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawCircle(12f, 12f, 12f, paint)
            paint.color = color
            canvas.drawCircle(12f, 12f, 10.6f, paint)
            paint.color = 0xFFFFFFFF.toInt()
            // An office is only a dot; the rest carry their picture inside the circle.
            if (art.isEmpty()) canvas.drawCircle(12f, 12f, 3.2f, paint)
            else canvas.drawBitmap(Art.bitmap(context, art), null, RectF(4.5f, 4.5f, 19.5f, 19.5f), paint)
            style.addImage(name, bitmap)
        }
    }
}
