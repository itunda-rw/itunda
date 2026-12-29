package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.concurrent.thread

private const val NAME = "bus-stops"
private const val CLOSE = 15.5

/** Bus stops on the map, close up: only those on screen are handed to the map, to stay light. */
object BusStops {
    fun add(context: Context, style: Style, map: MapLibreMap, main: (() -> Unit) -> Unit) {
        style.addImage(NAME, sign(context.resources.displayMetrics.density))
        style.addSource(GeoJsonSource(NAME))
        val layer = SymbolLayer(NAME, NAME).withProperties(PropertyFactory.iconImage(NAME), PropertyFactory.iconPadding(1f))
        layer.minZoom = CLOSE.toFloat()
        style.addLayer(layer)
        show(context, map, main)
    }

    /** Call when the map has come to rest. */
    fun show(context: Context, map: MapLibreMap, main: (() -> Unit) -> Unit) {
        if (map.cameraPosition.zoom < CLOSE) return
        val box = map.projection.visibleRegion.latLngBounds
        thread {
            val stops = BusData.bus(context.applicationContext)
                ?.inside(box.latitudeSouth, box.longitudeWest, box.latitudeNorth, box.longitudeEast) ?: return@thread
            main {
                val source = map.style?.takeIf { it.isFullyLoaded }?.getSourceAs<GeoJsonSource>(NAME) ?: return@main
                source.setGeoJson(
                    FeatureCollection.fromFeatures(
                        stops.map { stop ->
                            Feature.fromGeometry(Point.fromLngLat(stop.lon, stop.lat)).apply {
                                addStringProperty("name", stop.name)
                                addStringProperty("kind", "bus_stop")
                            }
                        },
                    ),
                )
            }
        }
    }

    /** A small blue square with a white bus on it. */
    private fun sign(density: Float): Bitmap {
        val side = (18 * density).toInt()
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(side / 18f, side / 18f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(RectF(0f, 0f, 18f, 18f), 5f, 5f, paint)
        paint.color = 0xFF2F6FD0.toInt()
        canvas.drawRoundRect(RectF(1f, 1f, 17f, 17f), 4f, 4f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(RectF(4.5f, 3.5f, 13.5f, 13f), 2f, 2f, paint)
        canvas.drawRect(5.5f, 13f, 7f, 14.8f, paint)
        canvas.drawRect(11f, 13f, 12.5f, 14.8f, paint)
        paint.color = 0xFF2F6FD0.toInt()
        canvas.drawRect(5.5f, 5f, 12.5f, 9f, paint)
        canvas.drawCircle(6.5f, 11f, 0.9f, paint)
        canvas.drawCircle(11.5f, 11f, 0.9f, paint)
        return bitmap
    }
}
