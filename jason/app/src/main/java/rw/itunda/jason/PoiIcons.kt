package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import org.maplibre.android.maps.Style

/**
 * The little round pictures of shops and offices on the map, drawn here so that no image has to be shipped.
 * The names are the ones maps/style.py asks for.
 */
object PoiIcons {
    private val icons: List<Triple<String, Int, Canvas.(Paint) -> Unit>> = listOf(
        Triple("poi-food", 0xFFF08A3C.toInt()) { p -> // fork and knife
            drawRect(7f, 5f, 8.6f, 19f, p); drawRect(5f, 5f, 6f, 10f, p); drawRect(9.6f, 5f, 10.6f, 10f, p); drawRect(5f, 9f, 10.6f, 11f, p)
            drawRoundRect(14f, 5f, 17.5f, 13f, 2f, 2f, p); drawRect(14f, 11f, 15.8f, 19f, p)
        },
        Triple("poi-cafe", 0xFFA9744F.toInt()) { p -> // cup
            drawRoundRect(5.5f, 9f, 15.5f, 18f, 3f, 3f, p); drawRect(5.5f, 9f, 15.5f, 12f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f
            drawArc(13.5f, 10f, 19f, 15f, -90f, 180f, false, p); drawLine(8.5f, 4.5f, 8.5f, 7f, p); drawLine(12f, 4.5f, 12f, 7f, p)
        },
        Triple("poi-shop", 0xFF8B7CF6.toInt()) { p -> // bag
            drawRoundRect(5.5f, 9f, 18.5f, 19f, 2f, 2f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f
            drawArc(8.5f, 4.5f, 15.5f, 13f, 180f, 180f, false, p)
        },
        Triple("poi-medical", 0xFFE8545B.toInt()) { p -> // cross
            drawRect(10f, 5f, 14f, 19f, p); drawRect(5f, 10f, 19f, 14f, p)
        },
        Triple("poi-pharmacy", 0xFF2FA57C.toInt()) { p -> // capsule
            rotate(45f, 12f, 12f); drawRoundRect(8.5f, 4f, 15.5f, 20f, 3.5f, 3.5f, p)
        },
        Triple("poi-bank", 0xFF3F86D8.toInt()) { p -> // columns under a roof
            drawPath(Path().apply { moveTo(12f, 4f); lineTo(20f, 9f); lineTo(4f, 9f); close() }, p)
            for (x in listOf(6f, 11f, 16f)) drawRect(x, 10.5f, x + 2f, 16.5f, p)
            drawRect(4.5f, 17.5f, 19.5f, 19.5f, p)
        },
        Triple("poi-school", 0xFF5B78A8.toInt()) { p -> // open book
            drawPath(Path().apply { moveTo(4f, 6f); lineTo(11.3f, 8f); lineTo(11.3f, 19f); lineTo(4f, 17f); close() }, p)
            drawPath(Path().apply { moveTo(20f, 6f); lineTo(12.7f, 8f); lineTo(12.7f, 19f); lineTo(20f, 17f); close() }, p)
        },
        Triple("poi-sight", 0xFF2E9E5B.toInt()) { p -> // star
            drawPath(
                Path().apply {
                    for (i in 0 until 10) {
                        val r = if (i % 2 == 0) 8.5f else 3.8f
                        val a = Math.toRadians(i * 36.0 - 90)
                        val x = 12f + r * Math.cos(a).toFloat()
                        val y = 12.3f + r * Math.sin(a).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                },
                p,
            )
        },
        Triple("poi-hotel", 0xFFC0568F.toInt()) { p -> // bed
            drawRect(4f, 6f, 6f, 19f, p); drawRect(4f, 13f, 20f, 16.5f, p); drawRect(18f, 13f, 20f, 19f, p)
            drawRoundRect(7f, 9f, 18.5f, 13f, 2f, 2f, p)
        },
        Triple("poi-office", 0xFF77738A.toInt()) { p -> drawCircle(12f, 12f, 4f, p) },
    )

    fun add(context: Context, style: Style, dark: Boolean) {
        val scale = context.resources.displayMetrics.density * 22f / 24f
        val side = (24 * scale).toInt()
        for ((name, color, draw) in icons) {
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap).apply { scale(scale, scale) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = if (dark) 0xFF13121B.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawCircle(12f, 12f, 12f, paint)
            paint.color = color
            canvas.drawCircle(12f, 12f, 10.6f, paint)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.save()
            // The picture sits inside the circle with room around it.
            canvas.scale(0.78f, 0.78f, 12f, 12f)
            canvas.draw(Paint(paint))
            canvas.restore()
            style.addImage(name, bitmap)
        }
    }
}
