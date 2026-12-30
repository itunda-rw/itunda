package rw.itunda.jason

import java.util.PriorityQueue

/** One line as mapped: its stops in order. The same line appears once per direction and branch. */
data class TransitLine(val name: String, val colour: String, val stops: List<Stop>)

data class Stop(val name: String, val lat: Double, val lon: Double)

/** One train: from [stops].first() to [stops].last() without changing. */
data class Ride(
    val line: String,
    val colour: String,
    val stops: List<Stop>,
    val seconds: Double = 0.0,
    /** On the platform before it leaves; [scheduled] once it comes from the timetable. */
    val wait: Double = WAIT,
    val scheduled: Boolean = false,
    /** Walking over from the train before; unused on the first. */
    val change: Double = CHANGE,
    val bus: Boolean = false,
    /** The line to draw along the roads, as lat, lon pairs; straight from stop to stop without it. */
    val path: DoubleArray? = null,
    /** Where the walk to this ride starts, on the first; the walk away ends at [end], on the last. */
    val start: Stop? = null,
    val end: Stop? = null,
    /** Those walks, and the one over from the ride before, as lat, lon pairs. */
    val walks: List<DoubleArray> = emptyList(),
) {
    val count get() = stops.size - 1
}

/** [walkTo] and [walkFrom] are metres; the exits are empty where the data has none. */
data class Trip(
    val seconds: Double,
    val rides: List<Ride>,
    val walkTo: Double,
    val walkFrom: Double,
    val exitIn: Exit? = null,
    val exitOut: Exit? = null,
) {
    /** How long they can stay put before setting out: the platform wait, less a margin to get there. */
    val hold: Double get() = rides.firstOrNull()?.takeIf { it.scheduled }?.let { (it.wait - MARGIN).coerceAtLeast(0.0) } ?: 0.0

    /** Door to door, leaving after [hold]. [seconds] is from now until they arrive. */
    val door: Double get() = seconds - hold
}

data class Exit(val number: String, val lat: Double, val lon: Double)

internal const val WALK = 1.25 / 1.3 // metres a second, allowing for streets not being straight
// Fitted to about two minutes a station, and to Naver's figure for a trip from 모란 to 서울역.
private const val TRAIN = 12.5
private const val DWELL = 30.0
internal const val WAIT = 120.0
internal const val CHANGE = 120.0
/** Stairs and finding the way, on top of the distance between the two platforms. */
private const val STAIRS = 150.0
/** Spare time on the platform, as walking times are only estimates. */
internal const val MARGIN = 90.0
/** Added when choosing, not to the time shown: people would rather not change for a minute or two. */
private const val RATHER_NOT = 90.0
private const val FEWEST = 1_200.0
private const val NEAR = 2_000.0

private fun apart(a: Stop, b: Stop) = PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon)

/** "수도권 전철 1호선" is just "1호선" to anyone in Seoul; other cities keep their name. */
fun lineLabel(name: String) = name
    .replace(Regex("^(서울 지하철|수도권 전철) ?"), "")
    .replace(" 도시철도", "")
    .replace(Regex(" ?(내선순환|외선순환|광역전철|일반열차|경인·경원 계통)$"), "")
    .replace("수인분당선", "수인·분당선")
    .trim()

/**
 * The quickest way by subway, chosen by distance with a fixed wait for each train and walk for each
 * change. [Timetable.apply] then puts real departure times on the trains it knows.
 */
class Subway(lines: List<TransitLine>, private val exits: List<Exit> = emptyList()) {
    private val stations = ArrayList<Stop>()
    private val colours = HashMap<String, String>()

    /** Neighbouring stations on each line, both ways. */
    private val next = HashMap<Pair<Int, String>, HashSet<Int>>()
    private val at = HashMap<Int, HashSet<String>>()
    private val platforms = HashMap<Pair<Int, String>, Stop>()

    private fun changing(station: Int, from: String, to: String): Double {
        val a = platforms[station to from] ?: return CHANGE
        val b = platforms[station to to] ?: return CHANGE
        return STAIRS + apart(a, b).coerceAtMost(500.0) / WALK
    }

    init {
        val named = HashMap<String, MutableList<Int>>()
        fun station(stop: Stop): Int {
            val same = named.getOrPut(stop.name) { mutableListOf() }
            // The same name in another city is another station.
            return same.firstOrNull { apart(stations[it], stop) < 600 }
                ?: stations.size.also { stations.add(stop); same.add(it) }
        }
        for (line in lines) {
            // Closed, or only running between airport terminals.
            if ("셔틀" in line.name || "자기부상" in line.name || "월미" in line.name) continue
            val label = lineLabel(line.name)
            colours.putIfAbsent(label, line.colour)
            val ids = line.stops.map(::station)
            ids.zip(line.stops).forEach { (id, stop) -> platforms.putIfAbsent(id to label, stop) }
            for ((a, b) in ids.zipWithNext()) {
                if (a == b) continue
                next.getOrPut(a to label) { HashSet() }.add(b)
                next.getOrPut(b to label) { HashSet() }.add(a)
                at.getOrPut(a) { HashSet() }.add(label)
                at.getOrPut(b) { HashSet() }.add(label)
            }
        }
        dropSkips()
    }

    /** A fast train's hop over several stations would make the stop count wrong, and the time too good. */
    private fun dropSkips() {
        val skips = ArrayList<Triple<Int, Int, String>>()
        for ((key, others) in next) {
            val (a, line) = key
            for (b in others) if (a < b && goesRound(a, b, line)) skips.add(Triple(a, b, line))
        }
        for ((a, b, line) in skips) {
            next[a to line]?.remove(b)
            next[b to line]?.remove(a)
        }
    }

    /** Whether the line also gets from [a] to [b] by way of the stations between them. */
    private fun goesRound(a: Int, b: Int, line: String): Boolean {
        val direct = apart(stations[a], stations[b])
        fun search(here: Int, gone: Double, seen: List<Int>): Boolean = next[here to line].orEmpty().any { to ->
            val far = gone + apart(stations[here], stations[to])
            when {
                far > direct * 1.25 + 100 || to in seen -> false
                to == b -> here != a
                seen.size > 8 -> false
                else -> search(to, far, seen + to)
            }
        }
        return search(a, 0.0, listOf(a))
    }

    /** Every station with the lines that call there, for the map. */
    fun served(): List<Pair<Stop, List<Pair<String, String>>>> =
        at.map { (station, lines) -> stations[station] to lines.sorted().map { it to colours.getValue(it) } }

    private fun near(point: Stop) = stations.indices.filter { it in at }
        .map { it to apart(stations[it], point) }.filter { it.second <= NEAR }.sortedBy { it.second }.take(6)

    /**
     * Sensible ways there, for the timetable to pick among: how much changing is disliked varies, and each
     * line of the first way is left out once, so that another way round gets a hearing.
     */
    fun candidates(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): List<Trip> {
        val first = route(fromLat, fromLon, toLat, toLon) ?: return emptyList()
        val others = listOf(0.0, 300.0, FEWEST).map { route(fromLat, fromLon, toLat, toLon, it) }
        val without = first.rides.map { it.line }.distinct().map { route(fromLat, fromLon, toLat, toLon, avoid = it) }
        return (listOf(first) + (others + without).filterNotNull())
            .distinctBy { trip -> trip.rides.map { Triple(it.line, it.stops.first().name, it.stops.last().name) } }
    }

    /** The quickest way, then the one with the fewest changes when that is a different one. */
    fun choices(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): List<Trip> {
        val best = route(fromLat, fromLon, toLat, toLon) ?: return emptyList()
        val easy = route(fromLat, fromLon, toLat, toLon, FEWEST)
        return listOfNotNull(best, easy?.takeIf { it.rides.size < best.rides.size })
    }

    /** The exit of a station closest to where they are coming from or going. */
    private fun exit(station: Stop, point: Stop) = exits
        .filter { apart(station, Stop("", it.lat, it.lon)) < 350 }
        .minByOrNull { apart(point, Stop("", it.lat, it.lon)) }

    /** Null when there is no station within reach of one end, or nothing to ride. */
    fun route(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        against: Double = RATHER_NOT,
        avoid: String? = null,
    ): Trip? {
        val from = near(Stop("", fromLat, fromLon))
        val to = near(Stop("", toLat, toLon)).toMap()
        if (from.isEmpty() || to.isEmpty()) return null
        val best = HashMap<Pair<Int, String>, Double>()
        val back = HashMap<Pair<Int, String>, Pair<Int, String>>()
        val open = PriorityQueue<Pair<Double, Pair<Int, String>>>(compareBy { it.first })
        fun reach(node: Pair<Int, String>, cost: Double, previous: Pair<Int, String>?) {
            if (cost >= (best[node] ?: Double.MAX_VALUE)) return
            best[node] = cost
            if (previous != null) back[node] = previous else back.remove(node)
            open.add(cost to node)
        }
        for ((station, meters) in from) for (line in at[station].orEmpty()) if (line != avoid) reach(station to line, meters / WALK + WAIT, null)
        var end: Pair<Int, String>? = null
        var total = Double.MAX_VALUE
        while (open.isNotEmpty()) {
            val (cost, node) = open.poll()!!
            if (cost >= total) break
            if (cost > best.getValue(node)) continue
            val (station, line) = node
            val walk = to[station]
            // Only an arrival by train counts, not a change made on the spot.
            if (walk != null && back[node]?.second == line && cost + walk / WALK < total) {
                total = cost + walk / WALK
                end = node
            }
            for (other in next[node].orEmpty()) {
                reach(other to line, cost + apart(stations[station], stations[other]) / TRAIN + DWELL, node)
            }
            for (change in at[station].orEmpty()) if (change != line && change != avoid) reach(station to change, cost + changing(station, line, change) + WAIT + against, node)
        }
        val last = end ?: return null
        val path = generateSequence(last) { back[it] }.toList().asReversed()
        val rides = ArrayList<Ride>()
        var run = mutableListOf(path.first())
        fun close() {
            if (run.size < 2) return
            val stops = run.map { stations[it.first] }
            val seconds = stops.zipWithNext().sumOf { (a, b) -> apart(a, b) / TRAIN + DWELL }
            val label = run.first().second
            val walked = rides.lastOrNull()?.let { changing(run.first().first, it.line, label) } ?: CHANGE
            rides.add(Ride(label, colours.getValue(label), stops, seconds, change = walked))
        }
        for (node in path.drop(1)) {
            if (node.second != run.last().second) {
                close()
                run = mutableListOf()
            }
            run.add(node)
        }
        close()
        if (rides.isEmpty()) return null
        val origin = Stop("", fromLat, fromLon)
        val goal = Stop("", toLat, toLon)
        val first = rides.first().stops.first()
        val final = rides.last().stops.last()
        val exitIn = exit(first, origin)
        val exitOut = exit(final, goal)
        val walkTo = apart(exitIn?.let { Stop("", it.lat, it.lon) } ?: first, origin)
        val walkFrom = apart(exitOut?.let { Stop("", it.lat, it.lon) } ?: final, goal)
        // Counted from the legs, so that the steps add up to the total.
        val seconds = walkTo / WALK + walkFrom / WALK + rides.sumOf { WAIT + it.seconds } + rides.drop(1).sumOf { it.change }
        return Trip(seconds, rides, walkTo, walkFrom, exitIn, exitOut)
    }
}

private fun station(stop: Stop, korean: Boolean) = if (korean) "${stop.name}역" else "${stop.name} station"

/** The journey as steps, one to a line. */
fun tripSteps(trip: Trip, korean: Boolean): String {
    val lines = ArrayList<String>()
    val first = trip.rides.first().stops.first()
    val inBy = trip.exitIn?.let { if (korean) " ${it.number}번 출구" else " exit ${it.number}" }.orEmpty()
    val outBy = trip.exitOut?.let { if (korean) " ${it.number}번 출구에서" else " from exit ${it.number}" }.orEmpty()
    lines.add((if (korean) "🚶 ${station(first, true)}$inBy 까지 " else "🚶 To ${station(first, false)}$inBy ").replace(" 까지", "까지") + MapActivity.distance(trip.walkTo))
    for (ride in trip.rides) {
        val towards = ride.stops[1].name
        lines.add(
            if (korean) "🚇 ${ride.line} ${ride.stops.first().name} → ${ride.stops.last().name} (${ride.count}정거장, $towards 방면)"
            else "🚇 ${ride.line} ${ride.stops.first().name} → ${ride.stops.last().name} (${ride.count} stops, towards $towards)",
        )
    }
    lines.add((if (korean) "🚶 내려서$outBy " else "🚶 Then walk$outBy ") + MapActivity.distance(trip.walkFrom))
    return lines.joinToString("\n")
}
