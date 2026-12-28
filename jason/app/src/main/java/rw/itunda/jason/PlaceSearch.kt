package rw.itunda.jason

import android.content.Context
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A named spot on Jason's map. */
data class Spot(val name: String, val english: String, val kind: String, val lat: Double, val lon: Double)

/** The places of Jason's own map, searched on the phone. */
object PlaceSearch {
    @Volatile private var spots: List<Pair<Spot, Pair<String, String>>>? = null

    private fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    fun parse(line: String): Spot? {
        val f = line.split('\t')
        if (f.size != 5) return null
        return Spot(f[0], f[1], f[2], f[3].toDoubleOrNull() ?: return null, f[4].toDoubleOrNull() ?: return null)
    }

    /** False when this build carries no map. */
    fun available(context: Context) = runCatching { context.assets.open("map/places.tsv").close() }.isSuccess

    /** Reads the list once. Call off the main thread. */
    private fun all(context: Context): List<Pair<Spot, Pair<String, String>>> =
        spots ?: synchronized(this) {
            spots ?: context.assets.open("map/places.tsv").bufferedReader().useLines { lines ->
                lines.mapNotNull(::parse).map { it to (plain(it.name) to plain(it.english)) }.toList()
            }.also { spots = it }
        }

    fun find(context: Context, query: String, near: Pair<Double, Double>? = null): List<Spot> = rank(all(context), query, near)

    /** The closest places of these kinds, within a few kilometres. Call off the main thread. */
    fun around(context: Context, kinds: Set<String>, lat: Double, lon: Double): List<Spot> =
        closest(all(context).map { it.first }, kinds, lat, lon)

    fun closest(list: List<Spot>, kinds: Set<String>, lat: Double, lon: Double): List<Spot> =
        list.asSequence().filter { it.kind in kinds }.map { it to meters(lat, lon, it.lat, it.lon) }
            .filter { it.second <= 3_000 }.sortedBy { it.second }.map { it.first }
            .distinctBy { it.name }.take(5).toList()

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
