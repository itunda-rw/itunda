package rw.itunda.maps

/** A line through the stops along the roads, or straight between them when the roads are not there. */
fun followed(router: Router?, stops: List<BusStop>): DoubleArray =
    router?.along(stops) ?: stops.flatMap { listOf(it.lat, it.lon) }.toDoubleArray()

class BusStop(val name: String, val lat: Double, val lon: Double)

/** One direction of one number: the stops it calls at, in order. */
/** [year] is set when the route comes from an old survey and not from today's map. */
class BusLine(val number: String, val stops: List<Int>, val year: String = "")

/** One ride: which number, and the stops passed from getting on to getting off. */
class Leg(val number: String, val stops: List<BusStop>, val year: String = "") {
    val meters = stops.zipWithNext().sumOf { (a, b) -> PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) * ROAD }
}

/** A journey by bus: walk to the first stop, one or two rides, walk on. */
class BusTrip(val legs: List<Leg>, val walkTo: Double, val walkFrom: Double) {
    /** A guess: there is no timetable to read, so each ride is given the same wait. */
    val seconds = (walkTo + walkFrom) * ROAD / WALKING + legs.sumOf { WAIT + it.meters / RIDING }
}

private const val ROAD = 1.3 // roads wind more than the straight line between two points
private const val WALKING = 1.25
private const val RIDING = 18 / 3.6
private const val WAIT = 600.0
/** How far someone will walk to or from a stop. */
private const val NEAR = 900.0
/** Stops this close count as the same place to change at. */
private const val CHANGE = 120.0

/** Kigali's buses as OpenStreetMap has them. */
class Bus(val stops: List<BusStop>, val lines: List<BusLine>) {
    private fun near(lat: Double, lon: Double, reach: Double) = stops.indices
        .map { it to PlaceSearch.meters(lat, lon, stops[it].lat, stops[it].lon) }
        .filter { it.second <= reach }.toMap()

    /** The line or lines of a number someone types: "302", "bus 302". Usually one for each direction. */
    fun numbered(asked: String): List<BusLine> {
        val number = asked.trim().lowercase().removePrefix("bus").removePrefix("bisi").trim()
        return lines.filter { it.number.lowercase() == number }.distinctBy { it.stops }
    }

    /** The numbers that call at the stop here, each with the stops still ahead of it. */
    fun calling(lat: Double, lon: Double): List<Leg> {
        val here = near(lat, lon, CHANGE)
        return lines.mapNotNull { line ->
            val on = line.stops.indexOfFirst { it in here }
            if (on < 0 || on == line.stops.lastIndex) null else Leg(line.number, line.stops.drop(on).map { stops[it] }, line.year)
        }.distinctBy { it.number to it.stops.last().name }.sortedBy { it.number }
    }

    /** The best ways by bus, quickest first: straight through where possible, otherwise changing once. */
    fun trips(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): List<BusTrip> {
        val starts = near(fromLat, fromLon, NEAR)
        val ends = near(toLat, toLon, NEAR)
        if (starts.isEmpty() || ends.isEmpty()) return emptyList()
        fun leg(line: BusLine, on: Int, off: Int) = Leg(line.number, line.stops.subList(on, off + 1).map { stops[it] }, line.year)
        val found = ArrayList<BusTrip>()
        for (line in lines) {
            var best: BusTrip? = null
            for (on in line.stops.indices) {
                val walk = starts[line.stops[on]] ?: continue
                for (off in on + 1 until line.stops.size) {
                    val rest = ends[line.stops[off]] ?: continue
                    val trip = BusTrip(listOf(leg(line, on, off)), walk, rest)
                    if (best == null || trip.seconds < best.seconds) best = trip
                }
            }
            best?.let(found::add)
        }
        if (found.isEmpty()) found += changing(starts, ends)
        return found.sortedBy { it.seconds }.distinctBy { trip -> trip.legs.joinToString { it.number } }.take(3)
    }

    private fun changing(starts: Map<Int, Double>, ends: Map<Int, Double>): List<BusTrip> {
        val out = ArrayList<BusTrip>()
        val closeBy = HashMap<Int, Set<Int>>()
        for (first in lines) {
            val on = first.stops.indices.firstOrNull { first.stops[it] in starts } ?: continue
            for (second in lines) {
                if (second.number == first.number) continue
                val off = second.stops.indices.lastOrNull { second.stops[it] in ends } ?: continue
                var best: BusTrip? = null
                for (change in on + 1 until first.stops.size) {
                    val at = stops[first.stops[change]]
                    val meet = closeBy.getOrPut(first.stops[change]) { near(at.lat, at.lon, CHANGE).keys }
                    val again = (0 until off).firstOrNull { second.stops[it] in meet } ?: continue
                    val trip = BusTrip(
                        listOf(
                            Leg(first.number, first.stops.subList(on, change + 1).map { stops[it] }, first.year),
                            Leg(second.number, second.stops.subList(again, off + 1).map { stops[it] }, second.year),
                        ),
                        starts.getValue(first.stops[on]), ends.getValue(second.stops[off]),
                    )
                    if (best == null || trip.seconds < best.seconds) best = trip
                }
                best?.let(out::add)
            }
        }
        return out
    }
}
