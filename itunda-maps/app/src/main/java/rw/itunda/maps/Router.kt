package rw.itunda.maps

import java.nio.ByteBuffer
import java.util.PriorityQueue
import kotlin.math.cos

enum class By { Moto, Drive, Walk }

/** What matters most about a way: time, staying off dirt roads, or distance. */
enum class Prefer { Fastest, Paved, Shortest }

/** A way there: how far, how long, the line to draw as lat, lon pairs, and where to turn. */
class Way(val meters: Double, val seconds: Double, val line: DoubleArray, val turns: List<Turn> = emptyList(), val unpaved: Double = 0.0)

private const val WALK_SPEED = 1.25 // metres a second
private const val FASTEST = 60 / 3.6
private const val MOTO = 1.1
private const val UNPAVED = 8
/** Bytes for one stretch in the file. */
private const val EDGE = 22
/** Nobody is walked farther than this, in a straight line. */
private const val LONGEST_WALK = 30_000.0
private const val LONG_TRIP = 60_000.0
/** Farther than this from any road and the point is off the map. */
private const val REACH = 600.0

/** Finds the way over our own road graph, built by maps/roads.py. No traffic. */
class Router(private val file: ByteBuffer) {
    // Everything stays in the file, mapped into memory: the roads of a country would not fit in the app's heap.
    private val nodes: Int
    private val edges: Int
    private val namesCount: Int
    private val nodesAt: Int
    private val mainAt: Int
    private val edgesAt: Int
    private val firstAt: Int
    private val linksAt: Int
    private val shapeAt: Int
    private val pointsCount: Int
    private val namesAt: Int
    /** Turns cars may not make, as stretch driven in on and stretch it may not leave by. */
    private val banned = HashSet<Long>()

    init {
        require(file.getInt(0) == 0x4A524433) { "not a road file" }
        nodes = file.getInt(4)
        edges = file.getInt(8)
        namesCount = file.getInt(12)
        val bans = file.getInt(16)
        pointsCount = file.getInt(20)
        nodesAt = 24
        mainAt = nodesAt + nodes * 8
        edgesAt = mainAt + nodes
        firstAt = edgesAt + edges * EDGE
        linksAt = firstAt + (nodes + 1) * 4
        shapeAt = linksAt + edges * 8
        val bansAt = shapeAt + pointsCount * 8
        namesAt = bansAt + bans * 8
        for (i in 0 until bans) banned.add(pair(file.getInt(bansAt + i * 8), file.getInt(bansAt + i * 8 + 4)))
    }

    private fun lat(n: Int) = file.getInt(nodesAt + n * 8)
    private fun lon(n: Int) = file.getInt(nodesAt + n * 8 + 4)
    private fun from(e: Int) = file.getInt(edgesAt + e * EDGE)
    private fun to(e: Int) = file.getInt(edgesAt + e * EDGE + 4)
    private fun length(e: Int) = file.getFloat(edgesAt + e * EDGE + 8)
    private fun street(e: Int) = file.getInt(edgesAt + e * EDGE + 12)
    private fun shapeStart(e: Int) = if (e == edges) pointsCount else file.getInt(edgesAt + e * EDGE + 16)
    private fun kmh(e: Int) = file.get(edgesAt + e * EDGE + 20).toInt()
    private fun flags(e: Int) = file.get(edgesAt + e * EDGE + 21).toInt()
    /** The stretches at junction n are links first(n) until first(n + 1). */
    private fun first(n: Int) = file.getInt(firstAt + n * 4)
    private fun link(i: Int) = file.getInt(linksAt + i * 4)

    private fun name(i: Int): String {
        if (i < 0) return ""
        val start = file.getInt(namesAt + i * 4)
        val text = ByteArray(file.getInt(namesAt + i * 4 + 4) - start)
        val at = namesAt + (namesCount + 1) * 4 + start
        for (j in text.indices) text[j] = file.get(at + j)
        return String(text, Charsets.UTF_8)
    }

    private fun pair(a: Int, b: Int) = a.toLong() shl 32 or b.toLong()

    private fun meters(a: Int, lat: Double, lon: Double) = PlaceSearch.meters(lat(a) / 1e6, lon(a) / 1e6, lat, lon)

    /** The closest junction a walker or driver can really get out from. */
    private fun nearest(lat: Double, lon: Double, how: By): Int? {
        val bit = if (how == By.Walk) 1 else 2
        val y = (lat * 1e6).toInt()
        val x = (lon * 1e6).toInt()
        val squeeze = cos(Math.toRadians(lat))
        var best = -1
        var closest = Double.MAX_VALUE
        for (n in 0 until nodes) {
            if (file.get(mainAt + n).toInt() and bit == 0) continue
            val dy = (lat(n) - y).toDouble()
            val dx = (lon(n) - x) * squeeze
            val d = dx * dx + dy * dy
            if (d < closest) {
                closest = d
                best = n
            }
        }
        return best.takeIf { it >= 0 && meters(it, lat, lon) <= REACH }
    }

    /**
     * The quickest way (A*), or null when either end is off the map or there is no way through. It searches
     * stretches in a direction (edge * 2, plus 1 when driven backwards), so that a banned turn can be refused.
     */
    @Synchronized
    fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, how: By, prefer: Prefer = Prefer.Fastest): Way? {
        if (how == By.Walk && PlaceSearch.meters(fromLat, fromLon, toLat, toLon) > LONGEST_WALK) return null
        val start = nearest(fromLat, fromLon, how) ?: return null
        val end = nearest(toLat, toLon, how) ?: return null
        if (start == end) return Way(0.0, 0.0, doubleArrayOf(lat(start) / 1e6, lon(start) / 1e6))
        val cost = FloatArray(edges * 2) { Float.MAX_VALUE }
        val came = IntArray(edges * 2) { -1 }
        val done = BooleanArray(edges * 2)
        // A long trip searched exactly takes far too long on a phone, so it leans harder towards the goal and may
        // settle for a way slightly slower than the best.
        val long = PlaceSearch.meters(fromLat, fromLon, toLat, toLon) > LONG_TRIP
        // For the shortest way the cost is metres; otherwise it is seconds.
        val short = prefer == Prefer.Shortest
        val top = if (short) 1.0 else if (how == By.Walk) WALK_SPEED else if (long) FASTEST / 1.6 else FASTEST * MOTO
        val endLat = lat(end) / 1e6
        val endLon = lon(end) / 1e6
        val open = PriorityQueue<Pair<Double, Int>>(64) { a, b -> a.first.compareTo(b.first) }
        fun leave(node: Int, arrivedBy: Int, sofar: Double) {
            for (i in first(node) until first(node + 1)) {
                val e = link(i)
                val forward = from(e) == node
                val allowed = if (how == By.Walk) 1 else if (forward) 2 else 4
                if (flags(e) and allowed == 0) continue
                if (how != By.Walk && arrivedBy >= 0 && (e == arrivedBy shr 1 || pair(arrivedBy shr 1, e) in banned)) continue
                // A moto gets past the queues a car sits in, on the same roads.
                val speed = if (how == By.Walk) WALK_SPEED else kmh(e) / 3.6 * if (how == By.Moto) MOTO else 1.0
                val rough = if (prefer == Prefer.Paved && flags(e) and UNPAVED != 0) 3.0 else 1.0
                val total = (sofar + if (short) length(e).toDouble() else length(e) / speed * rough).toFloat()
                val state = e * 2 + if (forward) 0 else 1
                if (total < cost[state]) {
                    cost[state] = total
                    came[state] = arrivedBy
                    open.add(total + meters(if (forward) to(e) else from(e), endLat, endLon) / top to state)
                }
            }
        }
        leave(start, -1, 0.0)
        while (open.isNotEmpty()) {
            val state = open.poll()!!.second
            if (done[state]) continue
            done[state] = true
            val head = if (state and 1 == 0) to(state shr 1) else from(state shr 1)
            if (head == end) return way(state, came, how)
            leave(head, state, cost[state].toDouble())
        }
        return null
    }

    /** The points of a stretch in the direction it is travelled, as lat, lon millionths. */
    private fun points(state: Int): List<Pair<Int, Int>> {
        val e = state shr 1
        val list = ArrayList<Pair<Int, Int>>()
        list.add(lat(from(e)) to lon(from(e)))
        for (p in shapeStart(e) until shapeStart(e + 1)) list.add(file.getInt(shapeAt + p * 8) to file.getInt(shapeAt + p * 8 + 4))
        list.add(lat(to(e)) to lon(to(e)))
        if (state and 1 == 1) list.reverse()
        return list
    }

    private fun way(last: Int, came: IntArray, how: By): Way {
        val path = generateSequence(last) { came[it].takeIf { before -> before >= 0 } }.toList().asReversed()
        val line = ArrayList<Double>()
        val turns = ArrayList<Turn>()
        var meters = 0.0
        var seconds = 0.0
        var unpaved = 0.0
        var before: List<Pair<Int, Int>>? = null
        for (state in path) {
            val points = points(state)
            val e = state shr 1
            val junction = if (state and 1 == 0) from(e) else to(e)
            // Only a real junction needs saying; a bend in the road does not.
            before?.let { earlier ->
                if (first(junction + 1) - first(junction) > 2) {
                    turnKind(bearing(earlier[earlier.size - 2], earlier.last()), bearing(points[0], points[1]))?.let {
                        turns.add(Turn(it, meters, name(street(e))))
                    }
                }
            }
            for (i in (if (before == null) 0 else 1) until points.size) {
                line.add(points[i].first / 1e6)
                line.add(points[i].second / 1e6)
            }
            meters += length(e)
            seconds += length(e) / if (how == By.Walk) WALK_SPEED else kmh(e) / 3.6 * if (how == By.Moto) MOTO else 1.0
            if (flags(e) and UNPAVED != 0) unpaved += length(e)
            before = points
        }
        return Way(meters, seconds, line.toDoubleArray(), turns, unpaved)
    }
}
