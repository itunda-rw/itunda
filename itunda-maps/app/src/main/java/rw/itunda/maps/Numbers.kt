package rw.itunda.maps

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.floor

/**
 * itunda's estimated house numbers, one to a building: along a named street after the City of Kigali's rule,
 * elsewhere within the village. They are not official, and every place they show says so.
 * The file is described in maps/house_numbers.py.
 */
class Numbers(private val data: ByteBuffer) {
    data class House(val number: Int, val sub: Int, val name: String, val inVillage: Boolean, val lat: Double, val lon: Double) {
        /** "13 KG 1 Avenue" ("13-1" for the next plot of the same section), or "No. 12, Amahoro village, Remera". */
        fun label(): String {
            if (!inVillage) return (if (sub == 0) "$number" else "$number-$sub") + " $name"
            val (village, sector) = name.split(", ").let { it[0] to it.getOrElse(1) { "" } }
            return t("No. $number, $village village, $sector", "Nimero $number, Umudugudu wa $village, $sector")
        }
    }

    private class Name(val text: String, val village: Boolean, val south: Int, val west: Int, val north: Int, val east: Int)

    private val rows = data.getInt(4)
    private val cols = data.getInt(8)
    private val south = data.getInt(12)
    private val west = data.getInt(16)
    private val records = HEAD + 4 * (rows * cols + 1)

    private val names: List<Name> by lazy {
        var at = records + RECORD * data.getInt(24)
        List(data.getInt(20)) {
            val words = ByteArray(data.getShort(at + 17).toInt() and 0xffff)
            for (i in words.indices) words[i] = data.get(at + 19 + i)
            Name(String(words, Charsets.UTF_8), data.get(at).toInt() == 1, data.getInt(at + 1), data.getInt(at + 5), data.getInt(at + 9), data.getInt(at + 13))
                .also { at += 19 + words.size }
        }
    }

    private fun byte(at: Int) = data.get(at).toInt() and 0xff
    private fun short(at: Int) = data.getShort(at).toInt() and 0xffff

    /** Every record in the squares that touch the box (millionths), as (record position, latitude, longitude). */
    private fun scan(s: Int, w: Int, n: Int, e: Int, each: (Int, Double, Double) -> Unit) {
        fun square(v: Int, count: Int) = Math.floorDiv(v, SQUARE).coerceIn(0, count - 1)
        for (row in square(s - south, rows)..square(n - south, rows)) {
            for (col in square(w - west, cols)..square(e - west, cols)) {
                val index = HEAD + 4 * (row * cols + col)
                for (i in data.getInt(index) until data.getInt(index + 4)) {
                    val at = records + RECORD * i
                    // The middle of the 1/256th of a square that was kept.
                    val lat = (south + row * SQUARE + (byte(at) + 0.5) * SQUARE / 256) / 1e6
                    val lon = (west + col * SQUARE + (byte(at + 1) + 0.5) * SQUARE / 256) / 1e6
                    each(at, lat, lon)
                }
            }
        }
    }

    private fun house(at: Int, lat: Double, lon: Double) =
        names[short(at + 5)].let { House(short(at + 2), byte(at + 4) and 127, it.text, it.village, lat, lon) }

    /** The numbered building nearest to a point, if one is within [within] metres. */
    fun at(lat: Double, lon: Double, within: Double = 20.0): House? {
        val y = floor(lat * 1e6).toInt()
        val x = floor(lon * 1e6).toInt()
        val reach = (within * 10).toInt()
        var best: House? = null
        var gap = within
        scan(y - reach, x - reach, y + reach, x + reach) { at, a, b ->
            val far = PlaceSearch.meters(lat, lon, a, b)
            if (far <= gap) { gap = far; best = house(at, a, b) }
        }
        return best
    }

    /** What is written on a building. */
    data class Label(val text: String, val lat: Double, val lon: Double)

    /** The numbers of the buildings in a box; a plot's number once, on its front building. */
    fun within(south: Double, west: Double, north: Double, east: Double, limit: Int = 1500): List<Label> {
        val found = mutableListOf<Label>()
        fun millionths(degrees: Double) = floor(degrees * 1e6).toInt()
        scan(millionths(south), millionths(west), millionths(north), millionths(east)) { at, lat, lon ->
            if (found.size < limit && byte(at + 4) < 128 && lat in south..north && lon in west..east) {
                val sub = byte(at + 4)
                found += Label(if (sub == 0) "${short(at + 2)}" else "${short(at + 2)}-$sub", lat, lon)
            }
        }
        return found
    }

    /** "13 KG 1 Avenue", "KG 1 Ave 13", "12 Amahoro": the buildings that go by it, nearest [near] first. */
    fun find(query: String, near: Pair<Double, Double>? = null, limit: Int = 10): List<House> {
        // "13-1" is one number; taken apart here, before the words are.
        val split = SUB.find(query)
        val sub = split?.groupValues?.get(2)?.toIntOrNull() ?: 0
        val typed = words(if (split == null) query else query.replaceRange(split.range, split.groupValues[1]))
        if (typed.size < 2) return emptyList()
        val first = typed.first().toIntOrNull()
        // "KN 27" is a street's name, not number 27 of a street called KN.
        val number = first ?: typed.last().toIntOrNull() ?: return emptyList()
        val rest = (if (first != null) typed.drop(1) else typed.dropLast(1)).filter { it != "no" && it != "number" }
        if (rest.isEmpty()) return emptyList()
        val wanted = rest.joinToString("")
        fun bare(name: String) = words(name).joinToString("").removeSuffix("street").removeSuffix("road").removeSuffix("avenue").removeSuffix("boulevard")
        var meant = names.indices.filter { i ->
            val name = names[i]
            if (name.village) {
                val parts = name.text.split(", ")
                val village = PlaceSearch.plain(parts[0])
                val sector = PlaceSearch.plain(parts.getOrElse(1) { "" })
                wanted == village || wanted == village + sector || wanted == village + "village" || wanted == village + "village" + sector
            } else words(name.text).joinToString("") == wanted
        }
        // "13 KN 27" for what is signed "KN 27 Street".
        if (meant.isEmpty() && wanted.any { it.isDigit() }) meant = names.indices.filter { !names[it].village && bare(names[it].text) == wanted }
        val found = mutableListOf<House>()
        for (i in meant) {
            val name = names[i]
            var hit: House? = null
            var main = false
            scan(name.south, name.west, name.north, name.east) { at, lat, lon ->
                if (!main && short(at + 5) == i && short(at + 2) == number && byte(at + 4) and 127 == sub) {
                    // A plot's buildings share its number; the one at the front is where a search should go.
                    main = byte(at + 4) < 128
                    if (main || hit == null) hit = house(at, lat, lon)
                }
            }
            hit?.let(found::add)
        }
        val from = near ?: (-1.95 to 30.06)
        return found.sortedBy { PlaceSearch.meters(from.first, from.second, it.lat, it.lon) }.take(limit)
    }

    companion object {
        private const val HEAD = 28
        private const val RECORD = 7
        private val SUB = Regex("(?<![A-Za-z0-9])(\\d+)-(\\d+)(?![A-Za-z0-9])")
        private const val SQUARE = 2_000

        private var held: Numbers? = null

        /** Read straight from the file; null until it is on the phone. */
        @Synchronized
        fun of(context: Context): Numbers? = held ?: MapStore.numbers(context).takeIf(File::exists)?.let { file ->
            RandomAccessFile(file, "r").use { Numbers(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }.also { held = it }
        }
    }
}
