package rw.itunda.jason

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A named spot on Jason's map. */
data class Spot(val name: String, val english: String, val kind: String, val lat: Double, val lon: Double)

/** The places of Jason's own map, searched on the phone. */
object PlaceSearch {
    private var db: SQLiteDatabase? = null

    private fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    private fun names(spot: Spot) = spot to (plain(spot.name) to plain(spot.english))

    /** False until the map has been downloaded. */
    fun available(context: Context) = MapStore.ready(context)

    @Synchronized
    private fun query(context: Context, where: String, args: Array<String>): List<Spot> {
        if (!available(context)) return emptyList()
        val open = db ?: SQLiteDatabase.openDatabase(MapStore.places(context).path, null, SQLiteDatabase.OPEN_READONLY).also { db = it }
        return open.rawQuery("SELECT name, english, kind, lat, lon FROM places WHERE $where", args).use { c ->
            generateSequence { if (c.moveToNext()) Spot(c.getString(0), c.getString(1), c.getString(2), c.getDouble(3), c.getDouble(4)) else null }.toList()
        }
    }

    /** Call off the main thread. Exact names are fetched first, so a common word cannot crowd them out. */
    fun find(context: Context, query: String, near: Pair<Double, Double>? = null): List<Spot> {
        val wanted = plain(query)
        if (wanted.length < 2) return emptyList()
        val exact = query(context, "key = ?1 OR english_key = ?1 LIMIT 300", arrayOf(wanted))
        val more = query(context, "instr(key, ?1) > 0 OR instr(english_key, ?1) > 0 LIMIT 600", arrayOf(wanted))
        return rank((exact + more).distinct().map(::names), query, near)
    }

    /** Every station point the map has under this name, with or without 역. Call off the main thread. */
    fun stations(context: Context, name: String): List<Pair<Double, Double>> =
        query(context, "kind = 'station' AND (key = ?1 OR key = ?2) LIMIT 20", arrayOf(plain(name), plain(name) + "역")).map { it.lat to it.lon }

    /** The closest places of these kinds, within a few kilometres. Call off the main thread. */
    fun around(context: Context, kinds: Set<String>, lat: Double, lon: Double, limit: Int = 5): List<Spot> {
        val marks = kinds.joinToString(",") { "?" }
        val box = arrayOf(lat - 0.03, lat + 0.03, lon - 0.04, lon + 0.04).map { it.toString() }
        val found = query(
            context,
            "kind IN ($marks) AND lat BETWEEN CAST(? AS REAL) AND CAST(? AS REAL) AND lon BETWEEN CAST(? AS REAL) AND CAST(? AS REAL)",
            (kinds.toList() + box).toTypedArray(),
        )
        return closest(found, kinds, lat, lon, limit)
    }

    /** Everything named within a few hundred metres of a point. Call off the main thread. */
    fun nearest(context: Context, lat: Double, lon: Double): List<Spot> = query(
        context,
        "lat BETWEEN CAST(? AS REAL) AND CAST(? AS REAL) AND lon BETWEEN CAST(? AS REAL) AND CAST(? AS REAL)",
        arrayOf(lat - 0.003, lat + 0.003, lon - 0.004, lon + 0.004).map { it.toString() }.toTypedArray(),
    )

    fun closest(list: List<Spot>, kinds: Set<String>, lat: Double, lon: Double, limit: Int = 5): List<Spot> =
        list.asSequence().filter { it.kind in kinds }.map { it to meters(lat, lon, it.lat, it.lon) }
            .filter { it.second <= 3_000 }.sortedBy { it.second }.map { it.first }
            .distinctBy { if (limit > 5) "${it.name} ${it.lat} ${it.lon}" else it.name }.take(limit).toList()

    fun search(list: List<Spot>, query: String, near: Pair<Double, Double>? = null): List<Spot> =
        rank(list.map { it to (plain(it.name) to plain(it.english)) }, query, near)

    /** Exact names first, then names starting with it, then containing it; stations and nearer ones ahead. */
    private fun rank(all: List<Pair<Spot, Pair<String, String>>>, query: String, near: Pair<Double, Double>?): List<Spot> {
        val wanted = plain(query)
        if (wanted.length < 2) return emptyList()
        return all.mapNotNull { (spot, names) ->
            val (name, english) = names
            val score = when {
                name == wanted || english == wanted -> 0
                name.startsWith(wanted) || english.startsWith(wanted) -> 1
                wanted in name || wanted in english -> 2
                else -> return@mapNotNull null
            }
            Triple(spot, score, name.length)
        }.sortedWith(
            compareBy<Triple<Spot, Int, Int>> { it.second }
                .thenBy { if (it.first.kind == "station") 0 else 1 }
                .thenBy { near?.let { from -> meters(from.first, from.second, it.first.lat, it.first.lon) } ?: it.third.toDouble() },
        ).take(20).map { it.first }
    }

    /** Straight-line distance. */
    fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = Math.toRadians(lat1)
        val b = Math.toRadians(lat2)
        val h = sin((b - a) / 2).let { it * it } + cos(a) * cos(b) * sin(Math.toRadians(lon2 - lon1) / 2).let { it * it }
        return 12_742_000 * asin(sqrt(h))
    }
}
