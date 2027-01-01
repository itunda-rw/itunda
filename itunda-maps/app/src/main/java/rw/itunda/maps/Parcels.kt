package rw.itunda.maps

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Plots as GeoJSON: the server's rings are already longitude first, as a polygon's are. */
internal object GeoJson {
    fun of(plots: List<Pair<String, String>>) = plots.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") { (number, rings) ->
        val safe = number.filter { it.isLetterOrDigit() }
        """{"type":"Feature","properties":{"plot":"$safe"},"geometry":{"type":"Polygon","coordinates":$rings}}"""
    }
}

/** One registered plot: its number from the land title, and its edge. */
class Plot(val upi: String, val outline: Outline)

/**
 * Plots from the National Land Authority's map server, asked only when someone looks one up or has plot lines
 * switched on: there are millions, far too many to carry. No owner's name is asked for or shown. The server states no terms of use.
 */
object Parcels {
    private const val ROOT = "https://geodata.rw/server/rest/services/LAISData/"

    // Districts in the order of their numbers, province by province, as a UPI counts them.
    private val DISTRICTS = listOf(
        listOf("Nyarugenge", "Gasabo", "Kicukiro"),
        listOf("Nyanza", "Gisagara", "Nyaruguru", "Huye", "Nyamagabe", "Ruhango", "Muhanga", "Kamonyi"),
        listOf("Karongi", "Rutsiro", "Rubavu", "Nyabihu", "Ngororero", "Rusizi", "Nyamasheke"),
        listOf("Rulindo", "Gakenke", "Musanze", "Burera", "Gicumbi"),
        listOf("Rwamagana", "Nyagatare", "Gatsibo", "Kayonza", "Kirehe", "Ngoma", "Bugesera"),
    )

    private val shapes = HashMap<String, Outline>()

    /** "1/2/9/2/9430" written the registry's way, "1/02/09/02/9430"; null if it is not a UPI. */
    fun upi(text: String): String? {
        val parts = Regex("\\s*(\\d)/(\\d{1,2})/(\\d{1,2})/(\\d{1,2})/(\\d{1,7})\\s*").matchEntire(text)?.destructured ?: return null
        val (province, district, sector, cell, plot) = parts
        return "$province/${district.padStart(2, '0')}/${sector.padStart(2, '0')}/${cell.padStart(2, '0')}/$plot"
    }

    /** The server's name for the district a UPI is in; Kigali's three share one. */
    fun service(district: String): String = if (district in DISTRICTS[0]) "Kigali_Parcels" else "${district}_Parcels"

    fun district(upi: String): String? = upi.split('/').let { DISTRICTS.getOrNull(it[0].toInt() - 1)?.getOrNull(it[1].toInt() - 1) }

    fun outline(upi: String): Outline? = synchronized(shapes) { shapes[upi] }

    private fun get(url: String): JSONObject {
        val line = URL(url).openConnection() as HttpURLConnection
        line.connectTimeout = 15_000
        line.readTimeout = 20_000
        try {
            // Said by number, so that a closed service can be told from a busy one.
            check(line.responseCode < 400) { "HTTP ${line.responseCode}" }
            val answer = JSONObject(line.inputStream.bufferedReader().readText())
            check(!answer.has("error")) { answer.getJSONObject("error").optString("message", "refused") }
            return answer
        } finally {
            line.disconnect()
        }
    }

    private class Layer(val url: String, val field: String)

    private val layers = HashMap<String, Layer>()

    /** Which layer of a district's service holds the plots, and what it calls the UPI: both asked of the server. */
    private fun layer(service: String): Layer = layers[service] ?: run {
        val base = "$ROOT$service/FeatureServer"
        val url = "$base/" + get("$base?f=json").getJSONArray("layers").getJSONObject(0).getInt("id")
        val sample = get("$url/query?where=1%3D1&outFields=*&resultRecordCount=1&returnGeometry=false&f=json")
            .getJSONArray("features").getJSONObject(0).getJSONObject("attributes")
        val names = sample.keys().asSequence().toList()
        val field = names.firstOrNull { it.equals("upi", ignoreCase = true) }
            ?: names.first { upi(sample.optString(it)) != null }
        Layer(url, field).also { layers[service] = it }
    }

    private fun first(layer: Layer, query: String): Plot? {
        val found = get("${layer.url}/query?$query&outFields=*&returnGeometry=true&outSR=4326&f=json").getJSONArray("features")
        if (found.length() == 0) return null
        val one = found.getJSONObject(0)
        val number = one.getJSONObject("attributes").getString(layer.field)
        val rings = one.getJSONObject("geometry").getJSONArray("rings")
        val outline = List(rings.length()) { r ->
            val ring = rings.getJSONArray(r)
            DoubleArray(ring.length() * 2) { ring.getJSONArray(it / 2).getDouble(if (it % 2 == 0) 1 else 0) }
        }
        synchronized(shapes) { shapes[number] = outline }
        return Plot(number, outline)
    }

    /**
     * The plots touching a box, as GeoJSON with each plot's own number (the end of its UPI), and how many there
     * are. Sends the box to the server. Off the main thread.
     */
    fun within(context: Context, south: Double, west: Double, north: Double, east: Double): Pair<String, Int> {
        val district = Areas.at(context, (south + north) / 2, (west + east) / 2)?.first?.district ?: return GeoJson.of(emptyList()) to 0
        val layer = synchronized(this) { layer(service(district)) }
        val found = get(
            "${layer.url}/query?geometry=$west%2C$south%2C$east%2C$north&geometryType=esriGeometryEnvelope&inSR=4326" +
                "&spatialRel=esriSpatialRelIntersects&outFields=${layer.field}&returnGeometry=true&outSR=4326&geometryPrecision=6&resultRecordCount=2000&f=json",
        ).getJSONArray("features")
        val plots = (0 until found.length()).mapNotNull { i ->
            val one = found.getJSONObject(i)
            val rings = one.optJSONObject("geometry")?.optJSONArray("rings") ?: return@mapNotNull null
            one.getJSONObject("attributes").optString(layer.field).substringAfterLast('/') to rings.toString()
        }
        return GeoJson.of(plots) to plots.size
    }

    /** The plot with this number. Null if the registry has none; throws if it cannot be asked. Off the main thread. */
    @Synchronized
    fun find(upi: String): Plot? {
        val layer = layer(service(district(upi) ?: return null))
        return first(layer, "where=" + URLEncoder.encode("${layer.field}='$upi'", "UTF-8"))
    }

    /** The plot under a point. Sends the point to the server. Off the main thread. */
    @Synchronized
    fun at(context: Context, lat: Double, lon: Double): Plot? {
        val district = Areas.at(context, lat, lon)?.first?.district ?: return null
        return first(layer(service(district)), "geometry=$lon%2C$lat&geometryType=esriGeometryPoint&inSR=4326&spatialRel=esriSpatialRelIntersects")
    }
}
