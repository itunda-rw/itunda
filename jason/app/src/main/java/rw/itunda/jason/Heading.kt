package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

/** "You are here, going this way", during guidance: a layer of its own, above the route. */
object Heading {
    private const val NAME = "heading"

    fun show(context: Context, style: Style, color: Int, lat: Double, lon: Double, degrees: Double) {
        val at = Point.fromLngLat(lon, lat)
        val source = style.getSourceAs<GeoJsonSource>(NAME)
        if (source != null) {
            source.setGeoJson(at)
        } else {
            style.addImage(NAME, arrow(context.resources.displayMetrics.density, color))
            style.addSource(GeoJsonSource(NAME, at))
            style.addLayer(
                SymbolLayer(NAME, NAME).withProperties(
                    PropertyFactory.iconImage(NAME),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    // Turns with the map, but stands facing the viewer however far the map is tilted.
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                ),
            )
        }
        style.getLayer(NAME)?.setProperties(PropertyFactory.iconRotate(degrees.toFloat()))
    }

    fun remove(style: Style) {
        style.removeLayer(NAME)
        style.removeSource(NAME)
    }

    private fun arrow(density: Float, color: Int): Bitmap {
        val side = (46 * density).toInt()
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(side / 44f, side / 44f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(22f, 22f, 21f, paint)
        paint.color = color
        canvas.drawCircle(22f, 22f, 18f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawPath(Path().apply { moveTo(22f, 9f); lineTo(32f, 32f); lineTo(22f, 26.5f); lineTo(12f, 32f); close() }, paint)
        return bitmap
    }
}
