package rw.itunda.maps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Home, work, starred places and the last ones looked at. Kept on the phone only. */
object SavedPlaces {
    const val HOME = "home"
    const val WORK = "work"
    const val STAR = "★"
    private const val RECENT = 8

    /** itunda's picture for a kind of saved place. */
    fun art(tag: String) = when (tag) { HOME -> "line-home"; WORK -> "briefcase"; else -> "line-star" }

    /** [own] is what the person calls it, such as "Mama's house"; empty when they have not said. */
    data class Saved(val tag: String, val spot: Spot, val own: String = "")

    private fun prefs(context: Context) = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    private fun read(context: Context, key: String): List<Saved> = runCatching {
        val list = JSONArray(prefs(context).getString(key, "[]"))
        (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            Saved(o.optString("tag"), Spot(o.getString("name"), "", o.optString("kind"), o.getDouble("lat"), o.getDouble("lon")), o.optString("own"))
        }
    }.getOrDefault(emptyList())

    private fun write(context: Context, key: String, list: List<Saved>) {
        val out = JSONArray()
        list.forEach { (tag, spot, own) ->
            out.put(JSONObject().put("tag", tag).put("name", spot.name).put("kind", spot.kind).put("lat", spot.lat).put("lon", spot.lon).put("own", own))
        }
        prefs(context).edit().putString(key, out.toString()).apply()
    }

    private fun same(a: Spot, b: Spot) = a.name == b.name && PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) < 30

    /** A saved place answers to the map's name for it and to the person's own. */
    private fun same(kept: Saved, spot: Spot) = same(kept.spot, spot) || kept.own.isNotEmpty() && same(kept.spot.copy(name = kept.own), spot)

    private fun called(kept: Saved) = if (kept.own.isEmpty()) kept else kept.copy(spot = kept.spot.copy(name = kept.own))

    /** Saved places, each under the name the person gave it. */
    fun all(context: Context): List<Saved> = read(context, "saved").sortedBy { listOf(HOME, WORK, STAR).indexOf(it.tag) }.map(::called)

    fun tags(context: Context, spot: Spot): Set<String> = read(context, "saved").filter { same(it, spot) }.map { it.tag }.toSet()

    fun ownName(context: Context, spot: Spot): String = read(context, "saved").firstOrNull { same(it, spot) }?.own.orEmpty()

    /** Names a saved place; blank words give it back the map's name. */
    fun rename(context: Context, spot: Spot, words: String) =
        write(context, "saved", read(context, "saved").map { if (same(it, spot)) it.copy(own = words.trim().take(60)) else it })

    /** Saved places whose names hold what was typed, by the person's name for them or the map's. */
    fun named(context: Context, query: String): List<Spot> {
        val wanted = PlaceSearch.plain(query)
        if (wanted.length < 2) return emptyList()
        return read(context, "saved").filter { wanted in PlaceSearch.plain(it.own) || wanted in PlaceSearch.plain(it.spot.name) }
            .map { called(it).spot }.distinct()
    }

    /** Puts the tag on the place, or takes it off if it has it. There is one home and one workplace. */
    fun toggle(context: Context, tag: String, spot: Spot) {
        val list = read(context, "saved")
        val had = list.any { it.tag == tag && same(it, spot) }
        val rest = list.filterNot { it.tag == tag && (tag != STAR || same(it, spot)) }
        // A second tag on a named place keeps the name and what the map calls it.
        val kept = list.firstOrNull { same(it, spot) }
        write(context, "saved", if (had) rest else rest + Saved(tag, kept?.spot ?: spot, kept?.own.orEmpty()))
    }

    fun forget(context: Context) = write(context, "recent", emptyList())

    fun recent(context: Context): List<Spot> = read(context, "recent").map { it.spot }

    fun looked(context: Context, spot: Spot) {
        if (spot.kind == "pin") return
        write(context, "recent", (listOf(Saved("", spot)) + read(context, "recent").filterNot { same(it.spot, spot) }).take(RECENT))
    }
}
