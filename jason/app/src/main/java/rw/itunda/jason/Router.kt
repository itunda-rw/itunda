package rw.itunda.jason

import java.nio.ByteBuffer
import java.util.PriorityQueue
import kotlin.math.cos

enum class By { Walk, Drive }

/** A way there: how far, how long, the line to draw as lat, lon pairs, and where to turn. */
class Way(val meters: Double, val seconds: Double, val line: DoubleArray, val turns: List<Turn> = emptyList())

private const val WALK_SPEED = 1.25 // metres a second
private const val FASTEST = 60 / 3.6
/** Farther than this from any road and the point is off the map. */
private const val REACH = 600.0

/** Finds the way over our own road graph, built by maps/roads.py. No traffic. */
class Router(data: ByteArray) {
    private val lats: IntArray
    private val lons: IntArray
    private val main: ByteArray
    private val from: IntArray
    private val to: IntArray
    private val length: FloatArray
    private val kmh: ByteArray
    private val flags: ByteArray
    private val shapeAt: IntArray
    private val shape: IntArray
    private val street: IntArray
    private val names: Array<String>
    /** Turns cars may not make, as edge driven in on and edge it may not leave by. */
    private val banned = HashSet<Long>()
    /** The edges at node n are links[first[n] until first[n + 1]]. */
    private val first: IntArray
    private val links: IntArray

    init {
        val file = ByteBuffer.wrap(data)
        require(file.int == 0x4A524432) { "not a road file" }
        val nodes = file.int
        val edges = file.int
        val named = file.int
        val bans = file.int
        names = Array(named) {
            val text = ByteArray(file.short.toInt() and 0xFFFF)
            file.get(text)
            String(text, Charsets.UTF_8)
        }
        street = IntArray(edges)
        lats = IntArray(nodes)
        lons = IntArray(nodes)
        main = ByteArray(nodes)
        for (n in 0 until nodes) {
            lats[n] = file.int
            lons[n] = file.int
            main[n] = file.get()
        }
        from = IntArray(edges)
        to = IntArray(edges)
        length = FloatArray(edges)
        kmh = ByteArray(edges)
        flags = ByteArray(edges)
        shapeAt = IntArray(edges + 1)
        var points = IntArray(1024)
        var used = 0
        for (e in 0 until edges) {
            from[e] = file.int
            to[e] = file.int
            length[e] = file.float
            kmh[e] = file.get()
            flags[e] = file.get()
            street[e] = file.int
            val count = file.short.toInt()
            if (used + count * 2 > points.size) points = points.copyOf(maxOf(points.size * 2, used + count * 2))
            repeat(count * 2) { points[used++] = file.int }
            shapeAt[e + 1] = used
        }
        shape = points
        repeat(bans) {
            val a = file.int
            file.int // the junction: two stretches only meet at one
            banned.add(pair(a, file.int))
        }
        first = IntArray(nodes + 1)
        for (e in 0 until edges) {
            first[from[e] + 1]++
            first[to[e] + 1]++
        }
        for (n in 0 until nodes) first[n + 1] += first[n]
        links = IntArray(edges * 2)
        val next = first.copyOf()
        for (e in 0 until edges) {
            links[next[from[e]]++] = e
            links[next[to[e]]++] = e
        }
    }

    private fun pair(a: Int, b: Int) = a.toLong() shl 32 or b.toLong()

    private fun meters(a: Int, lat: Double, lon: Double) = PlaceSearch.meters(lats[a] / 1e6, lons[a] / 1e6, lat, lon)

    /** The closest junction a walker or driver can really get out from. */
    private fun nearest(lat: Double, lon: Double, how: By): Int? {
        val bit = if (how == By.Walk) 1 else 2
        val y = (lat * 1e6).toInt()
        val x = (lon * 1e6).toInt()
        val squeeze = cos(Math.toRadians(lat))
        var best = -1
        var closest = Double.MAX_VALUE
        for (n in lats.indices) {
            if (main[n].toInt() and bit == 0) continue
            val dy = (lats[n] - y).toDouble()
            val dx = (lons[n] - x) * squeeze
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
    fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, how: By): Way? {
        val start = nearest(fromLat, fromLon, how) ?: return null
        val end = nearest(toLat, toLon, how) ?: return null
        if (start == end) return Way(0.0, 0.0, doubleArrayOf(lats[start] / 1e6, lons[start] / 1e6))
        val cost = DoubleArray(length.size * 2) { Double.MAX_VALUE }
        val came = IntArray(length.size * 2) { -1 }
        val done = BooleanArray(length.size * 2)
        val top = if (how == By.Walk) WALK_SPEED else FASTEST
        val endLat = lats[end] / 1e6
        val endLon = lons[end] / 1e6
        val open = PriorityQueue<Pair<Double, Int>>(64) { a, b -> a.first.compareTo(b.first) }
        fun leave(node: Int, arrivedBy: Int, sofar: Double) {
            for (i in first[node] until first[node + 1]) {
                val e = links[i]
                val forward = from[e] == node
                val allowed = if (how == By.Walk) 1 else if (forward) 2 else 4
                if (flags[e].toInt() and allowed == 0) continue
                if (how == By.Drive && arrivedBy >= 0 && (e == arrivedBy shr 1 || pair(arrivedBy shr 1, e) in banned)) continue
                val speed = if (how == By.Walk) WALK_SPEED else kmh[e] / 3.6
                val total = sofar + length[e] / speed
                val state = e * 2 + if (forward) 0 else 1
                if (total < cost[state]) {
                    cost[state] = total
                    came[state] = arrivedBy
                    open.add(total + meters(if (forward) to[e] else from[e], endLat, endLon) / top to state)
                }
            }
        }
        leave(start, -1, 0.0)
        while (open.isNotEmpty()) {
            val state = open.poll()!!.second
            if (done[state]) continue
            done[state] = true
            val head = if (state and 1 == 0) to[state shr 1] else from[state shr 1]
            if (head == end) return way(state, came, cost[state])
            leave(head, state, cost[state])
        }
        return null
    }

    /** The points of a stretch in the direction it is travelled, as lat, lon millionths. */
    private fun points(state: Int): List<Pair<Int, Int>> {
        val e = state shr 1
        val list = ArrayList<Pair<Int, Int>>()
        list.add(lats[from[e]] to lons[from[e]])
        for (p in shapeAt[e] until shapeAt[e + 1] step 2) list.add(shape[p] to shape[p + 1])
        list.add(lats[to[e]] to lons[to[e]])
        if (state and 1 == 1) list.reverse()
        return list
    }

    private fun way(last: Int, came: IntArray, seconds: Double): Way {
        val path = generateSequence(last) { came[it].takeIf { before -> before >= 0 } }.toList().asReversed()
        val line = ArrayList<Double>()
        val turns = ArrayList<Turn>()
        var meters = 0.0
        var before: List<Pair<Int, Int>>? = null
        for (state in path) {
            val points = points(state)
            val e = state shr 1
            val junction = if (state and 1 == 0) from[e] else to[e]
            // Only a real junction needs saying; a bend in the road does not.
            before?.let { earlier ->
                if (first[junction + 1] - first[junction] > 2) {
                    turnKind(bearing(earlier[earlier.size - 2], earlier.last()), bearing(points[0], points[1]))?.let {
                        turns.add(Turn(it, meters, names.getOrElse(street[e]) { "" }))
                    }
                }
            }
            for (i in (if (before == null) 0 else 1) until points.size) {
                line.add(points[i].first / 1e6)
                line.add(points[i].second / 1e6)
            }
            meters += length[e]
            before = points
        }
        return Way(meters, seconds, line.toDoubleArray(), turns)
    }
}
