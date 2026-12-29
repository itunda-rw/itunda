package rw.itunda.jason

/** One direction of a bus route: its number and the stops it calls at, in order. */
data class BusRoute(val number: String, val colour: String, val stops: List<Int>)

private const val CELL = 0.005 // about half a kilometre
private const val REACH = 600.0 // metres someone will walk to a bus
private const val SPEED = 5.5 // metres a second in town, between stops
private const val AT_STOP = 20.0
internal const val BUS_WAIT = 420.0

/**
 * Bus stops and the routes through them. There is no timetable in the data, so times are estimates from
 * distance, and only journeys on a single bus are offered.
 */
class Bus(val stops: List<Stop>, val routes: List<BusRoute>) {
    private val cells = HashMap<Pair<Int, Int>, MutableList<Int>>()
    private val calling = HashMap<Int, MutableList<BusRoute>>()

    init {
        stops.forEachIndexed { i, stop -> cells.getOrPut(cell(stop.lat, stop.lon)) { mutableListOf() }.add(i) }
        for (route in routes) for (stop in route.stops.distinct()) calling.getOrPut(stop) { mutableListOf() }.add(route)
    }

    private fun cell(lat: Double, lon: Double) = (lat / CELL).toInt() to (lon / CELL).toInt()

    private fun away(stop: Int, lat: Double, lon: Double) = PlaceSearch.meters(stops[stop].lat, stops[stop].lon, lat, lon)

    /** Stops within [meters] of a point, nearest first. */
    fun near(lat: Double, lon: Double, meters: Double = REACH, limit: Int = 40): List<Int> {
        val (row, column) = cell(lat, lon)
        val out = (meters / 400).toInt() + 1
        return (-out..out).flatMap { a -> (-out..out).flatMap { b -> cells[row + a to column + b].orEmpty() } }
            .map { it to away(it, lat, lon) }.filter { it.second <= meters }.sortedBy { it.second }.take(limit).map { it.first }
    }

    /** The stops inside a rectangle of the map. */
    fun inside(south: Double, west: Double, north: Double, east: Double, limit: Int = 250): List<Stop> {
        val (bottom, left) = cell(south, west)
        val (top, right) = cell(north, east)
        if (top - bottom > 20 || right - left > 20) return emptyList()
        return (bottom..top).asSequence().flatMap { a -> (left..right).asSequence().flatMap { b -> cells[a to b].orEmpty().asSequence() } }
            .map { stops[it] }.filter { it.lat in south..north && it.lon in west..east }.take(limit).toList()
    }

    /**
     * What calls at the stop at a point: each number once per direction, as the ride from there to the
     * end of its line.
     */
    fun from(lat: Double, lon: Double): List<Ride> = near(lat, lon, 30.0).flatMap { stop ->
        calling[stop].orEmpty().mapNotNull { route -> ride(route, route.stops.indexOf(stop), route.stops.lastIndex) }
    }.distinctBy { it.line to it.stops.last().name }.sortedWith(compareBy({ it.line.length }, { it.line }))

    private fun ride(route: BusRoute, on: Int, off: Int): Ride? {
        if (off <= on) return null
        val path = route.stops.subList(on, off + 1).map { stops[it] }
        val seconds = path.zipWithNext().sumOf { (a, b) -> PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) / SPEED + AT_STOP }
        return Ride(route.number, route.colour.ifEmpty { busColour(route.number) }, path, seconds)
    }

    /** The quickest journeys on one bus, one for each number, best first. */
    fun direct(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, limit: Int = 4): List<Trip> {
        val boarding = near(fromLat, fromLon).toSet()
        val alighting = near(toLat, toLon).toSet()
        if (boarding.isEmpty() || alighting.isEmpty()) return emptyList()
        val candidates = boarding.flatMap { calling[it].orEmpty() }.distinct()
        val trips = candidates.mapNotNull { route ->
            var best: Trip? = null
            for ((on, stop) in route.stops.withIndex()) {
                if (stop !in boarding) continue
                for (off in on + 1 until route.stops.size) {
                    if (route.stops[off] !in alighting) continue
                    val ride = ride(route, on, off) ?: continue
                    val walkTo = away(stop, fromLat, fromLon)
                    val walkFrom = away(route.stops[off], toLat, toLon)
                    val seconds = walkTo / WALK + BUS_WAIT + ride.seconds + walkFrom / WALK
                    if (seconds < (best?.seconds ?: Double.MAX_VALUE)) best = Trip(seconds, listOf(ride), walkTo, walkFrom)
                }
            }
            best?.let { route.number to it }
        }
        return trips.sortedBy { it.second.seconds }.distinctBy { it.first }.take(limit).map { it.second }
    }
}

/** The colours Korean buses are painted, told apart by the shape of the number. */
internal fun busColour(number: String): String = when {
    number.startsWith("M") || (number.length == 4 && number.startsWith("9")) -> "#E0453B" // express, red
    number.length == 3 -> "#2F6FD0" // trunk, blue
    number.length == 4 && number.first() in "1234567" -> "#3F9B4F" // branch, green
    else -> "#5B8C5A"
}
