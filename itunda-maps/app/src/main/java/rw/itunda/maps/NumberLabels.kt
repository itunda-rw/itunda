package rw.itunda.maps

import android.content.Context
import android.view.View
import android.widget.Toast
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.concurrent.thread

/**
 * House numbers written on the buildings close up, as Korea's maps write them. A number somebody has mapped comes
 * before itunda's estimate for that building; the first time, the person is told that the rest are estimates.
 */
object NumberLabels {
    private const val NAME = "house-numbers"
    const val FROM_ZOOM = 17.0
    private const val NOTHING = """{"type":"FeatureCollection","features":[]}"""

    private fun prefs(context: Context) = context.getSharedPreferences("map", Context.MODE_PRIVATE)
    fun on(context: Context) = prefs(context).getBoolean("numbers", true)
    fun show(context: Context, on: Boolean) = prefs(context).edit().putBoolean("numbers", on).commit()

    /** How many numbers were last written. */
    internal var drawn = 0
        private set
    private var asked = 0

    fun watch(map: MapLibreMap, view: View) {
        fun read() {
            val context = view.context.applicationContext
            val style = map.style ?: return
            val turn = ++asked
            if (!on(context) || map.cameraPosition.zoom < FROM_ZOOM) return lay(style, NOTHING)
            val seen = map.projection.visibleRegion.latLngBounds
            thread {
                val labels = runCatching { labels(context, seen.latitudeSouth, seen.longitudeWest, seen.latitudeNorth, seen.longitudeEast) }.getOrDefault(emptyList())
                view.post {
                    if (turn != asked || map.style !== style) return@post
                    drawn = labels.size
                    lay(style, geojson(labels))
                    if (labels.isNotEmpty() && !prefs(context).getBoolean("numbersTold", false)) {
                        prefs(context).edit().putBoolean("numbersTold", true).apply()
                        Toast.makeText(context, t("House numbers on the map are itunda's estimates", "Nimero z'inzu ku ikarita ni igereranyo rya itunda"), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        map.addOnCameraIdleListener(::read)
        (view as? MapView)?.addOnDidFinishLoadingStyleListener { view.post(::read) }
        read()
    }

    private fun labels(context: Context, south: Double, west: Double, north: Double, east: Double): List<Numbers.Label> {
        val real = PlaceSearch.numberedWithin(context, south, west, north, east)
        val estimated = Numbers.of(context)?.within(south, west, north, east).orEmpty().filter { one ->
            real.none { PlaceSearch.meters(one.lat, one.lon, it.lat, it.lon) <= 12 }
        }
        return real.map { Numbers.Label(it.street.substringBefore(' ').trimEnd(','), it.lat, it.lon) } + estimated
    }

    private fun geojson(labels: List<Numbers.Label>) = labels.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") {
        // A number is digits with at most a letter or a dash: nothing that needs escaping.
        val text = it.text.filter { c -> c.isLetterOrDigit() || c == '-' }
        """{"type":"Feature","properties":{"n":"$text"},"geometry":{"type":"Point","coordinates":[${it.lon},${it.lat}]}}"""
    }

    private fun lay(style: Style, geojson: String) {
        style.getSourceAs<GeoJsonSource>(NAME)?.let { return it.setGeoJson(geojson) }
        if (geojson == NOTHING) return
        style.addSource(GeoJsonSource(NAME, geojson))
        val layer = SymbolLayer(NAME, NAME).withProperties(
            PropertyFactory.textField(Expression.get("n")),
            PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
            PropertyFactory.textSize(11f),
            PropertyFactory.textColor(0xFF6B6F76.toInt()),
            PropertyFactory.textHaloColor(0xFFFFFFFF.toInt()),
            PropertyFactory.textHaloWidth(1.2f),
        )
        // Under the other names, so that where there is no room for both it is the number that gives way.
        val first = style.layers.firstOrNull { it is SymbolLayer }?.id
        if (first == null) style.addLayer(layer) else style.addLayerBelow(layer, first)
    }
}
