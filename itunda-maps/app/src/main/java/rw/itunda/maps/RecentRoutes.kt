package rw.itunda.maps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The last journeys looked up, so that the same one is a single tap away. Kept on the phone only. */
internal object RecentRoutes {
    private const val MOST = 4

    /** A null [from] is wherever the phone is at the time. [mode] is how they were going. */
    data class Route(val from: Spot?, val to: Spot, val mode: String)

    private fun prefs(context: Context) = context.getSharedPreferences("routes", Context.MODE_PRIVATE)

    private fun json(spot: Spot) = JSONObject().put("name", spot.name).put("kind", spot.kind).put("lat", spot.lat).put("lon", spot.lon)

    private fun spot(o: JSONObject) = Spot(o.getString("name"), "", o.optString("kind"), o.getDouble("lat"), o.getDouble("lon"))

    fun all(context: Context): List<Route> = runCatching {
        val list = JSONArray(prefs(context).getString("recent", "[]"))
        (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            Route(o.optJSONObject("from")?.let(::spot), spot(o.getJSONObject("to")), o.optString("mode"))
        }
    }.getOrDefault(emptyList())

    /** The same two ends again move to the top, with the way last taken. */
    fun newestFirst(list: List<Route>, route: Route): List<Route> {
        fun near(a: Spot?, b: Spot?) = if (a == null || b == null) a == b else PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) < 30
        return (listOf(route) + list.filterNot { near(it.from, route.from) && near(it.to, route.to) }).take(MOST)
    }

    fun add(context: Context, route: Route) {
        val out = JSONArray()
        newestFirst(all(context), route).forEach {
            out.put(JSONObject().put("to", json(it.to)).put("mode", it.mode).apply { it.from?.let { from -> put("from", json(from)) } })
        }
        prefs(context).edit().putString("recent", out.toString()).apply()
    }

    fun forget(context: Context) = prefs(context).edit().clear().apply()
}
