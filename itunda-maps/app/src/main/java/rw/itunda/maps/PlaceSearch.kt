package rw.itunda.maps

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A named spot on the map. */
data class Spot(
    val name: String, val english: String, val kind: String, val lat: Double, val lon: Double,
    val phone: String = "", val hours: String = "", val website: String = "", val street: String = "",
)

private val BUSINESSES = setOf("hotel", "guest_house", "business", "shop", "company", "commercial", "yes")
private val TOWNS = setOf("city", "town", "suburb", "village", "district", "sector", "cell")

/** The places of the map, searched on the phone. */
object PlaceSearch {
    private var db: SQLiteDatabase? = null

    internal fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    private fun names(spot: Spot) = spot to (plain(spot.name) to plain(spot.english))

    /** False until the map has been downloaded. */
    fun available(context: Context) = MapStore.ready(context)

    @Synchronized
    private fun query(context: Context, where: String, args: Array<String>): List<Spot> {
        if (!available(context)) return emptyList()
        val open = db ?: SQLiteDatabase.openDatabase(MapStore.places(context).path, null, SQLiteDatabase.OPEN_READONLY).also { db = it }
        return open.rawQuery("SELECT name, english, kind, lat, lon, phone, hours, website, street FROM places WHERE $where", args).use { c ->
            generateSequence { if (c.moveToNext()) Spot(
                // Some things worth finding, a fuel station or a moto stand, have no name of their own.
                c.getString(0).ifEmpty { kindName(c.getString(2)) }, c.getString(1), c.getString(2), c.getDouble(3), c.getDouble(4),
                c.getString(5), c.getString(6), c.getString(7), c.getString(8),
            ) else null }.toList()
        }
    }

    /** The mapped places in a box whose street begins with a real house number. */
    internal fun numberedWithin(context: Context, south: Double, west: Double, north: Double, east: Double): List<Spot> =
        query(context, "lat BETWEEN $south AND $north AND lon BETWEEN $west AND $east AND street GLOB '[0-9]*'", emptyArray())
            .filter { Address.numbered(it.street) }

    /** Call off the main thread. Also answers to what a spot is called in the street. */
    fun find(context: Context, query: String, near: Pair<Double, Double>? = null): List<Spot> {
        // The person's own names for places come before anything on the map.
        val mine = SavedPlaces.named(context, query)
        val map = public(context, query, near).map { Community.corrected(context, it) }
        // What people have added is not in the map's file: it comes after an address's own answers.
        return (mine + map.take(8) + Community.find(context, query) + map.drop(8)).distinctBy { it.lat to it.lon }.take(20)
    }

    private fun public(context: Context, query: String, near: Pair<Double, Double>?): List<Spot> {
        Nicknames.official(query)?.let { return lookUp(context, it, near) }
        val found = lookUp(context, query, near)
        val bare = Nicknames.bare(query) ?: return found
        // A place really called "Kwa Mutwe" is meant by its own name.
        if (found.any { plain(it.name) == plain(query) }) return found
        return (lookUp(context, bare, near) + found).distinct().take(20)
    }

    /** Exact names are fetched first, so a common word cannot crowd them out. */
    private fun lookUp(context: Context, query: String, near: Pair<Double, Double>?): List<Spot> {
        typed(context, query)?.let { return it }
        numbered(context, query, near).let { if (it.isNotEmpty()) return it }
        val wanted = plain(query)
        if (wanted.length < 2) return emptyList()
        val exact = query(context, "key = ?1 OR english_key = ?1 LIMIT 300", arrayOf(wanted))
        val more = query(context, "instr(key, ?1) > 0 OR instr(english_key, ?1) > 0 LIMIT 600", arrayOf(wanted))
        val named = rank((exact + more).distinct().map(::names), query, near)
        // Words are only puzzled over when the names themselves fall short, or the words ask for a kind or a street.
        val understood = understand(everything(context), Areas.sectors(context), query, near)
        val first = named.firstOrNull()?.let { plain(it.name).startsWith(wanted) || plain(it.english).startsWith(wanted) } == true
        asked = query to understood
        val found = when {
            understood.sure && (!first || words(query).size == 1) -> understood.spots + named
            understood.sure -> named + understood.spots
            else -> named.ifEmpty { understood.spots }
        }
        val all = found.distinct()
        return (if (understood.sure) all else areasFirst(all, Areas.sectors(context), wanted, near)).take(20)
    }

    /**
     * Someone typing an area's name means the area: its sector or district is offered with it, and a hotel or
     * shop that carries nothing but the area's name goes to the end.
     */
    internal fun areasFirst(found: List<Spot>, sectors: List<Spot>, wanted: String, near: Pair<Double, Double>? = null): List<Spot> {
        fun called(spot: Spot) = plain(spot.name) == wanted || plain(spot.english) == wanted
        val from = near?.takeIf { it.first in -2.9..-1.0 && it.second in 28.8..31.0 } ?: (-1.95 to 30.06)
        val areas = found.filter { it.kind in TOWNS && called(it) }
        val wider = sectors.filter(::called).sortedBy { meters(from.first, from.second, it.lat, it.lon) }.take(3)
        if (areas.isEmpty() && wider.isEmpty()) return found
        val rest = found - areas.toSet()
        val bare = rest.filter { it.kind in BUSINESSES && called(it) }
        return areas + wider + (rest - bare.toSet()) + bare
    }

    private var held: List<Spot>? = null

    @Volatile
    private var asked: Pair<String, Understood?> = "" to null

    private fun meant(query: String) = asked.takeIf { it.first == query }?.second

    /** The area the last search for these words looked around; its results are measured from there. */
    fun searchedAround(query: String): Spot? = meant(query)?.around

    /** The kinds of place these words asked for, if they asked for a kind. */
    fun searchedKinds(query: String): Set<String>? = meant(query)?.kinds

    /** Every place, read once. */
    private fun everything(context: Context): List<Spot> = held ?: query(context, "1", emptyArray()).also { if (it.isNotEmpty()) held = it }

    @Volatile
    private var latest = ""

    /** A plot number, a Plus Code or coordinates name one spot; null for ordinary words. */
    private fun typed(context: Context, query: String): List<Spot>? {
        latest = query
        Parcels.upi(query)?.let { number ->
            // The last digits may still be coming: the server is asked once the typing has stopped.
            Thread.sleep(800)
            if (latest != query) return emptyList()
            val plot = runCatching { Parcels.find(number) }.getOrNull() ?: return emptyList()
            val ring = plot.outline.first()
            val lat = (0 until ring.size step 2).map { ring[it] }.average()
            val lon = (1 until ring.size step 2).map { ring[it] }.average()
            val where = Areas.at(context, lat, lon)?.first?.let(::address).orEmpty()
            return listOf(Spot("UPI ${plot.upi}", "", "plot", lat, lon, street = where))
        }
        // A whole shared message pasted in: its link says where.
        val linked = query.takeIf { "://" in it || it.startsWith("geo:") }?.let(::spotIn)
        val (lat, lon) = linked ?: PlusCode.read(query) ?: coordinates(query) ?: return Areas.villages(context, query).ifEmpty { null }
        val where = fullAddress(context, lat, lon)
        return listOf(Spot(if (linked != null) t("Shared location", "Ahantu hoherejwe") else query.trim().uppercase(), "", "pin", lat, lon, street = where))
    }

    /** An address as typed or pasted, with or without the areas it is in. */
    private fun numbered(context: Context, query: String, near: Pair<Double, Double>?): List<Spot> {
        for (reading in AddressText.readings(query)) {
            val found = numberedAs(context, reading.main, near)
            if (found.isEmpty()) continue
            val there = found.filter { AddressText.isWithin(fullAddress(context, it.lat, it.lon), reading.within) }
            if (there.isNotEmpty()) return there
            // An area set off by a comma may be misremembered; one only guessed from the words must fit.
            if (!reading.must) return found
        }
        return emptyList()
    }

    /** A house number with its street or village: a number someone has really mapped comes before an estimate. */
    private fun numberedAs(context: Context, query: String, near: Pair<Double, Double>?): List<Spot> {
        val typed = words(query)
        if (typed.size < 2 || typed.none { word -> word.all { it.isDigit() } }) return emptyList()
        // "13 KN 27" is what is mapped as "13 KN 27 Street".
        fun bare(said: List<String>) = said.joinToString("").removeSuffix("street").removeSuffix("road").removeSuffix("avenue").removeSuffix("boulevard")
        val wanted = bare(typed)
        val real = query(context, "street GLOB '[0-9]*'", emptyArray()).filter { bare(words(it.street.substringBefore(','))) == wanted }
        if (real.isNotEmpty()) return real
        return Numbers.of(context)?.find(query, near).orEmpty().map {
            Spot(it.label(), "", "pin", it.lat, it.lon, street = fullAddress(context, it.lat, it.lon))
        }
    }

    /** The closest places of these kinds, within a few kilometres. Call off the main thread. */
    fun around(context: Context, kinds: Set<String>, lat: Double, lon: Double, limit: Int = 5, within: Double = 3_000.0): List<Spot> {
        val marks = kinds.joinToString(",") { "?" }
        val box = (within / 100_000).let { arrayOf(lat - it, lat + it, lon - it, lon + it) }.map { it.toString() }
        val found = query(
            context,
            "kind IN ($marks) AND lat BETWEEN CAST(? AS REAL) AND CAST(? AS REAL) AND lon BETWEEN CAST(? AS REAL) AND CAST(? AS REAL)",
            (kinds.toList() + box).toTypedArray(),
        )
        return closest(found, kinds, lat, lon, limit, within)
    }

    /** Everything named within a few hundred metres of a point. Call off the main thread. */
    fun nearest(context: Context, lat: Double, lon: Double): List<Spot> = query(
        context,
        "lat BETWEEN CAST(? AS REAL) AND CAST(? AS REAL) AND lon BETWEEN CAST(? AS REAL) AND CAST(? AS REAL)",
        arrayOf(lat - 0.003, lat + 0.003, lon - 0.004, lon + 0.004).map { it.toString() }.toTypedArray(),
    )

    /** The bus parks between which buses run from town to town: stops whose names say so. */
    fun terminals(context: Context): List<Spot> = query(
        context,
        "kind = 'bus_stop' AND (name LIKE ? OR name LIKE ? OR name LIKE ? OR name LIKE ?)",
        arrayOf("%taxi park%", "%bus park%", "%bus station%", "%bus terminal%"),
    )

    /** What OpenStreetMap itself has around a point, without the listings added from elsewhere. */
    fun surveyed(context: Context, lat: Double, lon: Double, reach: Double = 0.001): List<Spot> = query(
        context,
        "lat BETWEEN CAST(? AS REAL) AND CAST(? AS REAL) AND lon BETWEEN CAST(? AS REAL) AND CAST(? AS REAL) " +
            "AND rowid NOT IN (SELECT id FROM added)",
        arrayOf(lat - reach, lat + reach, lon - reach, lon + reach).map { it.toString() }.toTypedArray(),
    )

    fun closest(list: List<Spot>, kinds: Set<String>, lat: Double, lon: Double, limit: Int = 5, within: Double = 3_000.0): List<Spot> =
        list.asSequence().filter { it.kind in kinds }.map { it to meters(lat, lon, it.lat, it.lon) }
            .filter { it.second <= within }.sortedBy { it.second }.map { it.first }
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
                .thenBy { if (it.first.kind in TOWNS) 0 else 1 }
                .thenBy { near?.let { from -> meters(from.first, from.second, it.first.lat, it.first.lon) } ?: it.third.toDouble() },
        ).take(20).map { it.first }
    }

    /** Whether [best] is plainly the one place [query] names: an area called that, or the only thing called that. */
    internal fun means(best: Spot, all: List<Spot>, query: String): Boolean {
        val wanted = plain(query)
        fun called(spot: Spot) = plain(spot.name) == wanted || plain(spot.english) == wanted
        return called(best) && (best.kind in TOWNS || all.count(::called) == 1)
    }

    /** Straight-line distance. */
    fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = Math.toRadians(lat1)
        val b = Math.toRadians(lat2)
        val h = sin((b - a) / 2).let { it * it } + cos(a) * cos(b) * sin(Math.toRadians(lon2 - lon1) / 2).let { it * it }
        return 12_742_000 * asin(sqrt(h))
    }
}
