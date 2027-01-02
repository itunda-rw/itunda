package rw.itunda.maps

import android.content.Context
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import java.io.File
import kotlin.concurrent.thread

/**
 * The places people added or corrected, as approved on itunda's server. A copy is kept on the phone, so that
 * they are found without internet like everything else.
 */
internal object Community {
    class Added(val spot: Spot, val replaces: String)

    private var held: List<Added>? = null

    private fun file(context: Context) = File(context.filesDir, "community-places.json")

    private fun kind(category: String) = when (category) {
        "shop" -> "convenience"
        "market" -> "marketplace"
        "other" -> ""
        else -> category
    }

    private fun read(places: JSONArray): List<Added> = List(places.length()) { places.getJSONObject(it) }.map {
        fun said(key: String) = if (it.isNull(key)) "" else it.optString(key)
        Added(
            Spot(
                it.getString("name"), "", kind(it.getString("category")), it.getDouble("latitude"), it.getDouble("longitude"),
                phone = said("phone"), hours = said("openingHours"), website = said("website"),
            ),
            said("replacesName"),
        )
    }

    @Synchronized
    fun all(context: Context): List<Added> = held
        ?: runCatching { read(JSONArray(file(context).readText())) }.getOrDefault(emptyList()).also { held = it }

    /** Takes a fresh copy. Without internet, or before the server has them, the old copy stays. */
    fun sync(context: Context) {
        runCatching {
            val places = JSONArray()
            var page = 0
            do {
                val answer = Server.call("api/v1/maps/community-places?page=$page")
                val some = answer.getJSONArray("places")
                for (i in 0 until some.length()) places.put(some.getJSONObject(i))
                page++
            } while (answer.optBoolean("hasMore") && page < 20)
            val fresh = read(places)
            synchronized(this) {
                file(context).writeText(places.toString())
                held = fresh
            }
        }
    }

    /** What is known of a dot tapped on the map: an added place, or the map's own with any correction. */
    fun known(context: Context, lat: Double, lon: Double, name: String): Spot? =
        all(context).lastOrNull { it.spot.name == name && PlaceSearch.meters(lat, lon, it.spot.lat, it.spot.lon) <= 30 }?.spot
            ?: PlaceSearch.nearest(context, lat, lon).firstOrNull { it.name == name }?.let { corrected(context, it) }

    /** Draws the added places over the map, after asking the server once for any new ones. */
    fun watch(map: MapLibreMap, view: View) {
        val context = view.context.applicationContext
        fun draw() = map.style?.let { lay(context, it) }
        (view as? MapView)?.addOnDidFinishLoadingStyleListener { view.post { draw() } }
        draw()
        thread {
            sync(context)
            view.post { draw() }
        }
    }

    private fun lay(context: Context, style: Style) {
        val features = all(context).map {
            val properties = JSONObject().put("name", it.spot.name).put("kind", it.spot.kind)
            val point = JSONObject().put("type", "Point").put("coordinates", JSONArray().put(it.spot.lon).put(it.spot.lat))
            JSONObject().put("type", "Feature").put("properties", properties).put("geometry", point)
        }
        val geojson = JSONObject().put("type", "FeatureCollection").put("features", JSONArray(features)).toString()
        style.getSourceAs<GeoJsonSource>(LAYERS)?.let { return it.setGeoJson(geojson) }
        style.addSource(GeoJsonSource(LAYERS, geojson))
        style.addLayer(
            CircleLayer("community-dot", LAYERS).withProperties(
                PropertyFactory.circleRadius(6f), PropertyFactory.circleColor(0xFF8F89FF.toInt()),
                PropertyFactory.circleStrokeWidth(2f), PropertyFactory.circleStrokeColor(0xFFFFFFFF.toInt()),
            ).apply { minZoom = FROM_ZOOM },
        )
        style.addLayer(
            SymbolLayer("community-name", LAYERS).withProperties(
                PropertyFactory.textField(Expression.get("name")), PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(11f), PropertyFactory.textOffset(arrayOf(0f, 1.2f)), PropertyFactory.textColor(0xFF4A45A8.toInt()),
                PropertyFactory.textHaloColor(0xFFFFFFFF.toInt()), PropertyFactory.textHaloWidth(1.2f),
            ).apply { minZoom = FROM_ZOOM },
        )
    }

    private const val LAYERS = "community"
    private const val FROM_ZOOM = 14f

    /** Added places whose names hold every word typed. */
    fun find(context: Context, query: String): List<Spot> {
        val typed = words(query)
        if (typed.joinToString("").length < 2) return emptyList()
        return all(context).map { it.spot }.filter { spot ->
            val name = PlaceSearch.plain(spot.name)
            typed.all { it in name }
        }
    }

    /** A place from the map's own file as it has since been corrected. */
    fun corrected(context: Context, spot: Spot): Spot {
        // The last correction of a place is the one that counts.
        val one = all(context).lastOrNull {
            it.replaces.isNotEmpty() && PlaceSearch.plain(it.replaces) == PlaceSearch.plain(spot.name) &&
                PlaceSearch.meters(spot.lat, spot.lon, it.spot.lat, it.spot.lon) <= 50
        } ?: return spot
        return spot.copy(
            name = one.spot.name, phone = one.spot.phone.ifEmpty { spot.phone }, hours = one.spot.hours.ifEmpty { spot.hours },
            website = one.spot.website.ifEmpty { spot.website },
        )
    }
}
