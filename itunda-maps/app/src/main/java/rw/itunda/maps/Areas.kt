package rw.itunda.maps

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.nio.ByteBuffer

/** The village a point is in, and what that village belongs to. */
data class Area(val village: String, val cell: String, val sector: String, val district: String)

/** An outline is a list of rings, each as lat, lon, lat, lon and so on. */
typealias Outline = List<DoubleArray>

/** Villages, sectors and districts from the map's own file: where a point is, and where an area ends. */
object Areas {
    /** The way maps/areas.py writes a shape. */
    fun rings(shape: ByteArray): Outline {
        val bytes = ByteBuffer.wrap(shape)
        return List(bytes.int) { DoubleArray(bytes.int * 2) { bytes.int / 1e6 } }
    }

    /** Even-odd over all the rings, so that a hole is a hole. */
    fun inside(lat: Double, lon: Double, outline: Outline): Boolean {
        var hit = false
        for (ring in outline) {
            var j = ring.size - 2
            for (i in ring.indices step 2) {
                if ((ring[i] > lat) != (ring[j] > lat) && lon < (ring[j + 1] - ring[i + 1]) * (lat - ring[i]) / (ring[j] - ring[i]) + ring[i + 1]) hit = !hit
                j = i
            }
        }
        return hit
    }

    private fun <T> open(context: Context, use: (SQLiteDatabase) -> T): T? = runCatching {
        SQLiteDatabase.openDatabase(MapStore.areas(context).path, null, SQLiteDatabase.OPEN_READONLY).use(use)
    }.getOrNull()

    fun at(context: Context, lat: Double, lon: Double): Pair<Area, Outline>? = open(context) { db ->
        // No village reaches farther than a third of a degree, which lets the index do the narrowing.
        db.rawQuery(
            "SELECT name, cell, sector, district, shape FROM area WHERE level = 'village' AND south BETWEEN ? - 0.34 AND ? " +
                "AND north >= ? AND west <= ? AND east >= ?",
            arrayOf("$lat", "$lat", "$lat", "$lon", "$lon"),
        ).use { c ->
            while (c.moveToNext()) {
                val outline = rings(c.getBlob(4))
                if (inside(lat, lon, outline)) return@open Area(c.getString(0), c.getString(1), c.getString(2), c.getString(3)) to outline
            }
            null
        }
    }

    private var held: List<Spot>? = null

    /** The middle of every sector and district, as something to search around. */
    fun sectors(context: Context): List<Spot> = held ?: open(context) { db ->
        db.rawQuery("SELECT name, level, south, west, north, east FROM area WHERE level IN ('sector', 'district')", null).use { c ->
            generateSequence {
                if (c.moveToNext()) Spot(c.getString(0), "", c.getString(1), (c.getDouble(2) + c.getDouble(4)) / 2, (c.getDouble(3) + c.getDouble(5)) / 2) else null
            }.toList()
        }
    }.orEmpty().also { if (it.isNotEmpty()) held = it }

    /** "Inyarurembo Kiyovu" or "Nkama, Rugerero, Rubavu": a village, then anything it belongs to. */
    fun villages(context: Context, typed: String): List<Spot> {
        val words = typed.split(Regex("[,\\s]+")).map(PlaceSearch::plain)
            .filter { it.isNotEmpty() && it !in setOf("village", "cell", "sector", "district", "umudugudu", "akagari", "umurenge", "akarere", "wa", "ka") }
        if (words.size < 2) return emptyList()
        return open(context) { db ->
            // A village's name may itself be several words, so the longest start that is one wins.
            for (length in words.size - 1 downTo 1) {
                val rest = words.drop(length)
                val found = ArrayList<Spot>()
                db.rawQuery(
                    "SELECT name, cell, sector, district, south, west, north, east, shape FROM area WHERE level = 'village' AND key = ?",
                    arrayOf(words.take(length).joinToString("")),
                ).use { c ->
                    while (c.moveToNext() && found.size < 6) {
                        val area = Area(c.getString(0), c.getString(1), c.getString(2), c.getString(3))
                        val belongs = PlaceSearch.plain(area.cell + " " + area.sector + " " + area.district)
                        if (rest.all { it in belongs }) {
                            val (lat, lon) = AddressBrowse.within(rings(c.getBlob(8)))
                                ?: ((c.getDouble(4) + c.getDouble(6)) / 2 to (c.getDouble(5) + c.getDouble(7)) / 2)
                            found.add(Spot(area.village, "", "umudugudu", lat, lon, street = address(area)))
                        }
                    }
                }
                if (found.isNotEmpty()) return@open found
            }
            emptyList()
        }.orEmpty()
    }

    /** The edge of the village, sector or district that a search result stands for; null for anything else. */
    fun outline(context: Context, spot: Spot): Outline? {
        val level = when (spot.kind) {
            "umudugudu" -> return at(context, spot.lat, spot.lon)?.second
            "sector", "district" -> spot.kind
            "plot" -> return Parcels.outline(spot.name.removePrefix("UPI "))
            else -> return null
        }
        val key = PlaceSearch.plain(spot.name.replace(Regex("(?i)\\b(sector|district|umurenge|akarere)\\b"), ""))
        return open(context) { db ->
            db.rawQuery("SELECT shape FROM area WHERE level = ? AND key = ?", arrayOf(level, key)).use { c ->
                val all = ArrayList<Outline>()
                while (c.moveToNext()) all.add(rings(c.getBlob(0)))
                // Several sectors share a name: the one the result sits in, or failing that the closest.
                all.firstOrNull { inside(spot.lat, spot.lon, it) }
                    ?: all.minByOrNull { PlaceSearch.meters(spot.lat, spot.lon, it[0][0], it[0][1]) }
            }
        }
    }
}

/** Every corner of an outline, for fitting the camera around it. */
fun whole(outline: Outline): DoubleArray = DoubleArray(outline.sumOf { it.size }).also { all ->
    var at = 0
    for (ring in outline) {
        ring.copyInto(all, at)
        at += ring.size
    }
}

/** An address as it is given here: the road, then village, cell, sector and district. Off the main thread. */
fun fullAddress(context: Context, lat: Double, lon: Double): String = listOfNotNull(
    runCatching { MapStore.router(context)?.streetAt(lat, lon) }.getOrNull()?.ifEmpty { null },
    Areas.at(context, lat, lon)?.first?.let(::address),
).joinToString(", ")
