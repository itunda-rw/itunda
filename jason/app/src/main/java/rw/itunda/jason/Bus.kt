package rw.itunda.jason

import java.time.LocalDateTime

/** One direction of a bus route: its number and the stops it calls at, in order. */
data class BusRoute(
    val number: String,
    val colour: String,
    val stops: List<Int>,
    val hours: Hours? = null,
    /** Where in [stops] it turns back, for hours that differ by direction; 0 if unknown. */
    val turn: Int = 0,
)

private const val CELL = 0.005 // about half a kilometre
private const val REACH = 600.0 // metres someone will walk to a bus
private const val SPEED = 5.5 // metres a second in town, between stops
private const val AT_STOP = 20.0
private const val CHANGE_WALK = 200.0
private const val WORTH_CHANGING = 420.0
internal const val BUS_WAIT = 420.0

/** The official routes from tools/busroutes.py, read from their packed text. */
internal fun officialBuses(packed: java.io.InputStream): Bus {
    val lines = java.util.zip.GZIPInputStream(packed).bufferedReader().readLines()
    val count = lines.first().toInt()
    val stops = lines.subList(1, count + 1).map { line ->
        val (name, lat, lon) = line.split('|')
        Stop(name, lat.toInt() / 1e5, lon.toInt() / 1e5)
    }
    val routes = lines.drop(count + 1).filter { it.isNotEmpty() }.map { line ->
        val part = line.split('|')
        val hours = if (part.size < 5) null else Hours(spans(part[3]), spans(part[4]))
        BusRoute(part[0], "", part[1].split(' ').map(String::toInt), hours, part.getOrNull(2)?.toInt() ?: 0)
    }
    return Bus(stops, routes)
}

/**
 * The official routes, with the map's own added where the official files say nothing: a map route
 * stays only if most of its stops are far from every official stop.
 */
internal fun withOthers(official: Bus, map: Bus): Bus {
    val stops = ArrayList(official.stops)
    val routes = ArrayList(official.routes)
    val moved = HashMap<Int, Int>()
    for (route in map.routes) {
        val covered = route.stops.count { official.near(map.stops[it].lat, map.stops[it].lon, 300.0, 1).isNotEmpty() }
        if (covered * 2 > route.stops.size) continue
        routes.add(route.copy(stops = route.stops.map { old -> moved.getOrPut(old) { stops.add(map.stops[old]); stops.lastIndex } }))
    }
    return Bus(stops, routes)
}

/**
 * Bus stops and the routes through them. Riding times are estimates from distance; waits come from a route's
 * hours and interval where known. Journeys take one bus, or two with one change. Without a time to set out
 * at, every route counts as running.
 */
class Bus(val stops: List<Stop>, val routes: List<BusRoute>) {
    private val cells = HashMap<Pair<Int, Int>, MutableList<Int>>()
    private val calling = HashMap<Int, MutableList<BusRoute>>()
    private val rides = java.util.IdentityHashMap<BusRoute, DoubleArray>()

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

    /** Seconds of riding from the start of the route to each of its stops. */
    private fun along(route: BusRoute) = rides.getOrPut(route) {
        route.stops.zipWithNext().runningFold(0.0) { sofar, (a, b) -> sofar + hop(a, b) }.toDoubleArray()
    }

    /** How long to wait for this bus at stop [index], getting there [after] seconds from [at]; null if it is not running. */
    private fun waiting(route: BusRoute, index: Int, after: Double, at: LocalDateTime?): Double? {
        if (at == null) return BUS_WAIT
        val time = at.plusSeconds(after.toLong())
        val hours = route.hours ?: return if (runsAt(route, time.toLocalTime())) BUS_WAIT else null
        val back = route.turn in 1..index
        return hours.wait(time, along(route)[index] - along(route)[if (back) route.turn else 0], back)
    }

    /** What calls at the stop at a point, with each route's hours for the day and whether it can be caught [at] then. */
    fun board(lat: Double, lon: Double, at: LocalDateTime): List<Calling> = near(lat, lon, 30.0).flatMap { stop ->
        calling[stop].orEmpty().mapNotNull { route ->
            val index = route.stops.indexOf(stop)
            val ride = ride(route, index, route.stops.lastIndex) ?: return@mapNotNull null
            val spans = route.hours?.let { if (route.turn in 1..index) it.down else it.up }
            Calling(ride, spans != null, spans?.get(dayType(at.toLocalDate())), waiting(route, index, 0.0, at) != null)
        }
    }.distinctBy { it.ride.line to it.ride.stops.last().name }.sortedWith(compareBy({ !it.running }, { it.ride.line.length }, { it.ride.line }))

    private fun ride(route: BusRoute, on: Int, off: Int): Ride? {
        if (off <= on) return null
        val path = route.stops.subList(on, off + 1).map { stops[it] }
        val seconds = path.zipWithNext().sumOf { (a, b) -> PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) / SPEED + AT_STOP }
        return Ride(route.number, route.colour.ifEmpty { busColour(route.number) }, path, seconds, wait = BUS_WAIT, change = 0.0, bus = true)
    }

    /**
     * Journeys on two buses, changing at a stop or a short walk from it: the best one for each second bus,
     * best first. [rides] are in the order they are taken.
     */
    fun changing(
        fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, limit: Int = 3, at: LocalDateTime? = null,
    ): List<Trip> {
        class First(val cost: Double, val route: BusRoute, val on: Int, val off: Int, val wait: Double)
        val boarding = near(fromLat, fromLon).toSet()
        val alighting = near(toLat, toLon).toSet()
        if (boarding.isEmpty() || alighting.isEmpty()) return emptyList()

        // The soonest each stop can be reached on one bus.
        val reach = HashMap<Int, First>()
        for (route in boarding.flatMap { calling[it].orEmpty() }.distinct()) {
            var on = -1
            var sofar = 0.0
            var waited = 0.0
            for (i in route.stops.indices) {
                if (on >= 0) {
                    sofar += hop(route.stops[i - 1], route.stops[i])
                    if (sofar < (reach[route.stops[i]]?.cost ?: Double.MAX_VALUE)) reach[route.stops[i]] = First(sofar, route, on, i, waited)
                }
                if (route.stops[i] in boarding) {
                    val walk = away(route.stops[i], fromLat, fromLon) / WALK
                    val wait = waiting(route, i, walk, at)
                    if (wait != null && (on < 0 || walk + wait < sofar)) {
                        on = i
                        sofar = walk + wait
                        waited = wait
                    }
                }
            }
        }

        val walks = HashMap<Int, List<Int>>()
        val found = alighting.flatMap { calling[it].orEmpty() }.distinct().mapNotNull { route ->
            // Backwards along the second bus, keeping the best place to get off after each stop.
            var after = Double.MAX_VALUE
            var off = -1
            var best = Double.MAX_VALUE
            var chosen: Trip? = null
            for (i in route.stops.indices.reversed()) {
                val stop = route.stops[i]
                if (i < route.stops.lastIndex && off >= 0) after += hop(stop, route.stops[i + 1])
                if (off >= 0) {
                    for (other in walks.getOrPut(stop) { near(stops[stop].lat, stops[stop].lon, CHANGE_WALK, 12) }) {
                        val first = reach[other] ?: continue
                        if (first.route.number == route.number) continue
                        val walk = away(other, stops[stop].lat, stops[stop].lon)
                        val there = first.cost + walk / WALK
                        if (there + after >= best) continue
                        val wait = waiting(route, i, there, at) ?: continue
                        val total = there + wait + after
                        if (total >= best) continue
                        val one = ride(first.route, first.on, first.off) ?: continue
                        val two = ride(route, i, off) ?: continue
                        best = total
                        chosen = Trip(
                            total,
                            listOf(one.copy(wait = first.wait), two.copy(wait = wait, change = walk / WALK)),
                            away(first.route.stops[first.on], fromLat, fromLon),
                            away(route.stops[off], toLat, toLon),
                        )
                    }
                }
                if (stop in alighting) {
                    val here = away(stop, toLat, toLon) / WALK
                    if (off < 0 || here < after) {
                        after = here
                        off = i
                    }
                }
            }
            chosen
        }
        return found.sortedBy { it.seconds }.distinctBy { it.rides.first().line }.take(limit)
    }

    private fun hop(a: Int, b: Int) = PlaceSearch.meters(stops[a].lat, stops[a].lon, stops[b].lat, stops[b].lon) / SPEED + AT_STOP

    /** One bus where that is nearly as quick, otherwise one change. */
    fun journeys(
        fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, at: LocalDateTime? = null,
    ): List<Trip> {
        val one = direct(fromLat, fromLon, toLat, toLon, at = at)
        val best = one.firstOrNull()?.seconds ?: Double.MAX_VALUE
        val two = changing(fromLat, fromLon, toLat, toLon, at = at).filter { it.seconds < best - WORTH_CHANGING }
        return (one + two).sortedBy { it.seconds }.take(4)
    }

    /** The quickest journeys on one bus, one for each number, best first. */
    fun direct(
        fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, limit: Int = 4, at: LocalDateTime? = null,
    ): List<Trip> {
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
                    val wait = waiting(route, on, walkTo / WALK, at) ?: continue
                    val seconds = walkTo / WALK + wait + ride.seconds + walkFrom / WALK
                    if (seconds < (best?.seconds ?: Double.MAX_VALUE)) best = Trip(seconds, listOf(ride.copy(wait = wait)), walkTo, walkFrom)
                }
            }
            best?.let { route.number to it }
        }
        return trips.sortedBy { it.second.seconds }.distinctBy { it.first }.take(limit).map { it.second }
    }
}

/** A number at a stop: [known] when the route has official hours, [span] today's, [running] if catchable now. */
data class Calling(val ride: Ride, val known: Boolean, val span: Span?, val running: Boolean)

/** The colours Korean buses are painted, told apart by the shape of the number. */
internal fun busColour(number: String): String = when {
    number.startsWith("M") || (number.length == 4 && number.startsWith("9")) -> "#E0453B" // express, red
    number.length == 3 -> "#2F6FD0" // trunk, blue
    number.length == 4 && number.first() in "1234567" -> "#3F9B4F" // branch, green
    else -> "#5B8C5A"
}

/** For routes without known hours: between one and four in the morning only night buses, numbered N…, count. */
fun nightHours(time: java.time.LocalTime) = time.hour in 1..3

fun runsAt(route: BusRoute, time: java.time.LocalTime) = !nightHours(time) || route.number.startsWith("N")
