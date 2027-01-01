package rw.itunda.maps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/** The longest round distance, 1, 2 or 5 times a power of ten, that is no longer than [most] metres. */
internal fun scaleStep(most: Double): Int {
    var ten = 1
    while (ten * 10 <= most) ten *= 10
    return ten * if (most >= ten * 5) 5 else if (most >= ten * 2) 2 else 1
}

/** A needle that shows where north is once the map has been turned, and turns it back when tapped. */
internal class Compass(context: Context, private val looks: MapLooks) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var bearing = 0f
        set(value) {
            field = value
            visibility = if (value > 0.5f && value < 359.5f) VISIBLE else GONE
            invalidate()
        }

    init {
        background = looks.rounded(looks.card, 24)
        elevation = looks.dp(3).toFloat()
        contentDescription = t("Turn north up", "Erekeza amajyaruguru hejuru")
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        canvas.rotate(-bearing, x, y)
        fun half(tip: Float, color: Int) {
            paint.color = color
            canvas.drawPath(Path().apply { moveTo(x, y + tip); lineTo(x - looks.dp(6), y); lineTo(x + looks.dp(6), y); close() }, paint)
        }
        half(-looks.dp(15).toFloat(), 0xFFD93025.toInt())
        half(looks.dp(15).toFloat(), looks.faint)
    }
}

/** How far a stretch of the screen is on the ground. */
internal class ScaleBar(context: Context, private val looks: MapLooks) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = looks.dp(11).toFloat() }
    var words = ""
        private set
    private var long = 0f

    /** [perPixel] metres of ground under one pixel of screen. */
    fun show(perPixel: Double) {
        if (perPixel <= 0 || perPixel.isNaN()) return
        val meters = scaleStep(perPixel * looks.dp(80))
        long = (meters / perPixel).toFloat()
        words = if (meters < 1000) "$meters m" else "${meters / 1000} km"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val left = looks.dp(8).toFloat()
        val base = height - looks.dp(2).toFloat()
        paint.color = looks.text
        paint.strokeWidth = looks.dp(2).toFloat()
        canvas.drawLine(left, base, left + long, base, paint)
        canvas.drawLine(left, base, left, base - looks.dp(5), paint)
        canvas.drawLine(left + long, base, left + long, base - looks.dp(5), paint)
        canvas.drawText(words, left + looks.dp(3), base - looks.dp(5), paint)
    }
}

/** The compass above the corner buttons and the scale above the credit, both following the camera. */
internal class MapTools(private val looks: MapLooks, root: FrameLayout, side: LinearLayout) {
    val compass = Compass(root.context, looks)
    val scale = ScaleBar(root.context, looks)

    init {
        side.addView(compass, 0, LinearLayout.LayoutParams(looks.dp(48), looks.dp(48)).apply { gravity = Gravity.END })
        root.addView(scale, root.indexOfChild(side), FrameLayout.LayoutParams(looks.dp(100), looks.dp(22), Gravity.BOTTOM or Gravity.START).apply { bottomMargin = looks.dp(Tabs.BAR + 18) })
    }

    fun watch(map: MapLibreMap, view: View) {
        fun read() {
            compass.bearing = map.cameraPosition.bearing.toFloat()
            // Measured off the screen itself, a hundred pixels across its middle.
            val y = view.height / 2f
            val a: LatLng = map.projection.fromScreenLocation(android.graphics.PointF(view.width / 2f - 50f, y))
            val b: LatLng = map.projection.fromScreenLocation(android.graphics.PointF(view.width / 2f + 50f, y))
            if (view.width > 0) scale.show(PlaceSearch.meters(a.latitude, a.longitude, b.latitude, b.longitude) / 100)
        }
        map.addOnCameraMoveListener(::read)
        map.addOnCameraIdleListener(::read)
        PlotLines.watch(map, view)
        NumberLabels.watch(map, view)
        Community.watch(map, view)
        compass.setOnClickListener {
            map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).bearing(0.0).build()), 300)
        }
        read()
    }
}
