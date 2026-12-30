package rw.itunda.jason

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Home, work, starred places and the last ones looked at. Kept on the phone only. */
object SavedPlaces {
    const val HOME = "집"
    const val WORK = "회사"
    const val STAR = "★"
    private const val RECENT = 8

    /** itunda's picture for a kind of saved place. */
    fun art(tag: String) = when (tag) { HOME -> "line-home"; WORK -> "briefcase"; else -> "line-star" }

    data class Saved(val tag: String, val spot: Spot)

    private fun prefs(context: Context) = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    private fun read(context: Context, key: String): List<Saved> = runCatching {
        val list = JSONArray(prefs(context).getString(key, "[]"))
        (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            Saved(o.optString("tag"), Spot(o.getString("name"), "", o.optString("kind"), o.getDouble("lat"), o.getDouble("lon")))
        }
    }.getOrDefault(emptyList())

    private fun write(context: Context, key: String, list: List<Saved>) {
        val out = JSONArray()
        list.forEach { (tag, spot) ->
            out.put(JSONObject().put("tag", tag).put("name", spot.name).put("kind", spot.kind).put("lat", spot.lat).put("lon", spot.lon))
        }
        prefs(context).edit().putString(key, out.toString()).apply()
    }

    private fun same(a: Spot, b: Spot) = a.name == b.name && PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) < 30

    fun all(context: Context): List<Saved> = read(context, "saved").sortedBy { listOf(HOME, WORK, STAR).indexOf(it.tag) }

    fun tags(context: Context, spot: Spot): Set<String> = read(context, "saved").filter { same(it.spot, spot) }.map { it.tag }.toSet()

    /** Puts the tag on the place, or takes it off if it has it. There is one home and one workplace. */
    fun toggle(context: Context, tag: String, spot: Spot) {
        val list = read(context, "saved")
        val had = list.any { it.tag == tag && same(it.spot, spot) }
        val rest = list.filterNot { it.tag == tag && (tag != STAR || same(it.spot, spot)) }
        write(context, "saved", if (had) rest else rest + Saved(tag, spot))
    }

    /** "집" and "회사", as they might be typed in the chat. */
    fun named(context: Context, name: String): Spot? {
        val tag = when (name.trim().lowercase()) {
            "집", "우리 집", "우리집", "home", "my place" -> HOME
            "회사", "직장", "사무실", "work", "office", "my office" -> WORK
            else -> return null
        }
        return read(context, "saved").firstOrNull { it.tag == tag }?.spot
    }

    fun recent(context: Context): List<Spot> = read(context, "recent").map { it.spot }

    /** A way they looked up: [from] is null for wherever they were. */
    data class Route(val from: Spot?, val to: Spot)

    fun routes(context: Context): List<Route> = read(context, "routes").let { list ->
        list.indices.filter { list[it].tag == "to" }.map { i -> Route(list.getOrNull(i - 1)?.takeIf { it.tag == "from" }?.spot, list[i].spot) }
    }

    fun routed(context: Context, from: Spot?, to: Spot) {
        if (to.name == "현재 위치" || to.name == "선택한 위치" || from?.name == "선택한 위치") return
        val kept = (listOf(Route(from, to)) + routes(context).filterNot { sameRoute(it, Route(from, to)) }).take(RECENT / 2)
        write(context, "routes", kept.flatMap { listOfNotNull(it.from?.let { spot -> Saved("from", spot) }, Saved("to", it.to)) })
    }

    private fun sameRoute(a: Route, b: Route) = same(a.to, b.to) &&
        (a.from == null && b.from == null || a.from != null && b.from != null && same(a.from, b.from))

    fun looked(context: Context, spot: Spot) {
        if (spot.name == "선택한 위치") return
        write(context, "recent", (listOf(Saved("", spot)) + read(context, "recent").filterNot { same(it.spot, spot) }).take(RECENT))
    }
}
