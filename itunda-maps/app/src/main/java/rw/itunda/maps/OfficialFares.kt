package rw.itunda.maps

import android.content.Context

/** One line of RURA's table of fares between towns. [via] is empty when there is only the one way. */
class FareLine(val from: String, val to: String, val via: String, val fare: Int, val start: Pair<Double, Double>?, val end: Pair<Double, Double>?) {
    fun reversed() = FareLine(to, from, via, fare, end, start)
}

/**
 * RURA's fares in force from 6 April 2026, carried on the phone. A fare is only given when both ends of the
 * journey are at a line's towns; anything else is left to the estimate by distance.
 */
object OfficialFares {
    /** How near a line's town one has to be for its fare to be the one to pay. */
    private const val NEAR = 4_000.0

    private var kept: List<FareLine>? = null

    fun load(context: Context): List<FareLine> = kept
        ?: context.assets.open("intercity-fares.tsv").bufferedReader().useLines { parse(it) }.also { kept = it }

    fun parse(lines: Sequence<String>): List<FareLine> = lines.filterNot { it.startsWith("#") || it.isBlank() }.map { line ->
        val cell = line.split('\t')
        fun point(at: Int) = cell.getOrNull(at)?.toDoubleOrNull()?.let { it to cell[at + 1].toDouble() }
        FareLine(cell[0], cell[1], cell[2], cell[3].toInt(), point(4), point(6))
    }.toList()

    /**
     * The line from [start] to [end], either way round. Where two roads have their own fares, the one nearest
     * [estimate], what the road distance suggests. A fare far from that estimate is for some other journey.
     */
    fun find(lines: List<FareLine>, start: Pair<Double, Double>, end: Pair<Double, Double>, estimate: Int): FareLine? {
        fun away(at: Pair<Double, Double>, town: Pair<Double, Double>, name: String): Double {
            val far = PlaceSearch.meters(at.first, at.second, town.first, town.second)
            // Anywhere in Kigali one can take the bus from Nyabugogo, but a station close by comes first.
            val inTown = name == "Nyabugogo" && Fares.inKigali(at.first, at.second)
            return if (inTown) minOf(far, NEAR) else far
        }
        val near = lines.asSequence().flatMap { sequenceOf(it, it.reversed()) }.mapNotNull { line ->
            val a = away(start, line.start ?: return@mapNotNull null, line.from)
            val b = away(end, line.end ?: return@mapNotNull null, line.to)
            if (a > NEAR || b > NEAR || line.fare < estimate * 0.7 || line.fare > estimate * 1.35) null else line to a + b
        }.toList()
        val closest = near.minByOrNull { it.second }?.first ?: return null
        return near.map { it.first }.filter { it.from == closest.from && it.to == closest.to }.minByOrNull { kotlin.math.abs(it.fare - estimate) }
    }
}
