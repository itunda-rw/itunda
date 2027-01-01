package rw.itunda.maps

import android.content.Context
import android.view.View
import android.widget.Toast
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.concurrent.thread

/**
 * Registered plots drawn over the map, each with its number, as Korea's maps offer their land register. Fetched
 * from the National Land Authority for the part on screen while switched on, and never kept on the phone.
 */
object PlotLines {
    private const val NAME = "plot-lines"
    private const val NUMBERS = "plot-numbers"
    const val FROM_ZOOM = 15.8
    private const val NOTHING = """{"type":"FeatureCollection","features":[]}"""

    private fun prefs(context: Context) = context.getSharedPreferences("map", Context.MODE_PRIVATE)
    fun on(context: Context) = prefs(context).getBoolean("plots", false)
    fun show(context: Context, on: Boolean) = prefs(context).edit().putBoolean("plots", on).commit()

    /** How many plots the last answer drew. */
    internal var drawn = 0
        private set
    private var asked = 0

    fun watch(map: MapLibreMap, view: View) {
        fun read(told: Boolean) {
            val context = view.context.applicationContext
            val style = map.style ?: return
            val turn = ++asked
            if (!on(context)) return
            if (map.cameraPosition.zoom < FROM_ZOOM) {
                lay(style, NOTHING)
                if (told) say(context, t("Zoom in to see plot lines", "Egereza urebe imbibi z'ibibanza"))
                return
            }
            val seen = map.projection.visibleRegion.latLngBounds
            thread {
                val found = runCatching { Parcels.within(context, seen.latitudeSouth, seen.longitudeWest, seen.latitudeNorth, seen.longitudeEast) }
                view.post {
                    // The map may have moved on, or changed its style, while the server was answering.
                    if (turn != asked || map.style !== style || !on(context)) return@post
                    found.onSuccess { (geojson, count) -> drawn = count; lay(style, geojson) }
                        .onFailure { say(context, t("Could not reach the land registry", "Ntibishobotse kubaza")) }
                }
            }
        }
        map.addOnCameraIdleListener { read(false) }
        // Also after the style is drawn afresh, which is what switching the lines on does.
        (view as? MapView)?.addOnDidFinishLoadingStyleListener { view.post { read(true) } }
        read(false)
    }

    private fun say(context: Context, words: String) = Toast.makeText(context, words, Toast.LENGTH_SHORT).show()

    private fun lay(style: Style, geojson: String) {
        style.getSourceAs<GeoJsonSource>(NAME)?.let { return it.setGeoJson(geojson) }
        style.addSource(GeoJsonSource(NAME, geojson))
        style.addLayer(LineLayer(NAME, NAME).withProperties(PropertyFactory.lineColor(0xFFC0602B.toInt()), PropertyFactory.lineWidth(1.2f)))
        style.addLayer(
            SymbolLayer(NUMBERS, NAME).withProperties(
                PropertyFactory.textField(Expression.get("plot")),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(10f),
                PropertyFactory.textColor(0xFF8A3F16.toInt()),
                PropertyFactory.textHaloColor(0xFFFFFFFF.toInt()),
                PropertyFactory.textHaloWidth(1.2f),
            ).apply { minZoom = 15.8f },
        )
    }
}
