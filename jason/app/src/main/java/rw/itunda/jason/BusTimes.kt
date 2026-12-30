package rw.itunda.jason

import android.content.Context
import java.io.DataInputStream
import java.io.InputStream
import java.time.LocalDateTime
import java.util.zip.GZIPInputStream

private const val HOURS = 72 // 24 for a weekday, Saturday and Sunday
private const val STEP = 4.0

/** How slow each hour is, as a share of the daytime average. */
private fun DataInputStream.slowness() = DoubleArray(HOURS) { readUnsignedByte() / 100.0 }

/** One route's hops through the day. [block] holds [HOURS] bytes for each, or is null if none were measured. */
class RouteTimes(private val block: ByteArray?, private val slowness: DoubleArray) {
    /** Seconds measured from the route's stop [hop] to the next, on that kind of day at that hour. */
    fun seconds(hop: Int, day: Int, hour: Int): Double? {
        val units = block?.getOrNull(hop * HOURS + day * 24 + hour)?.toInt()?.and(0xFF) ?: return null
        return if (units == 0) null else units * STEP
    }

    fun slow(day: Int, hour: Int) = slowness[day * 24 + hour]
}

/** Seoul's measured bus times, packed by tools/bustimes.py. */
class BusTimes(packed: InputStream) {
    private val slowness: DoubleArray
    private val routes = HashMap<Int, ByteArray>()

    init {
        val data = DataInputStream(GZIPInputStream(packed).buffered())
        slowness = data.slowness()
        while (true) {
            val first = data.read()
            if (first < 0) break
            val place = (first shl 8) or data.readUnsignedByte()
            val block = ByteArray(data.readUnsignedShort() * HOURS)
            data.readFully(block)
            routes[place] = block
        }
    }

    /** For the route at this place in buses.bin; a block of the wrong length belongs to other data. */
    fun route(place: Int, hops: Int) = RouteTimes(routes[place]?.takeIf { it.size == hops * HOURS }, slowness)
}

/** What the buses' hours say about driving in and around Seoul. */
object Traffic {
    @Volatile private var slowness: DoubleArray? = null

    fun near(lat: Double, lon: Double) = lat in 37.2..37.8 && lon in 126.6..127.4

    /** A drive as long as it usually is when setting out [at]. Elsewhere it is left alone. */
    fun slowed(context: Context, way: Way, from: Pair<Double, Double>, at: LocalDateTime): Way {
        if (!near(from.first, from.second)) return way
        val slow = slowness ?: runCatching {
            context.assets.open("bustimes.bin").use { DataInputStream(GZIPInputStream(it)).slowness() }
        }.getOrNull()?.also { slowness = it } ?: return way
        return Way(way.meters, way.seconds * slow[dayType(at.toLocalDate()) * 24 + at.hour], way.line, way.turns)
    }
}
