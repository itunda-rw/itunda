package rw.itunda.jason

import java.nio.ByteBuffer
import java.util.PriorityQueue
import kotlin.math.cos

enum class Travel { Walk, Drive }

/** A way there: how far, how long, and the line to draw as lat, lon pairs. */
class Way(val meters: Double, val seconds: Double, val line: DoubleArray)

private const val WALK_SPEED = 1.25 // metres a second
private const val FASTEST = 60 / 3.6
/** Farther than this from any road and the point is off the map. */
private const val REACH = 600.0

/** Finds the way over our own road graph, built by maps/roads.py. No traffic, no turn restrictions. */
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
    /** The edges at node n are links[first[n] until first[n + 1]]. */
    private val first: IntArray
    private val links: IntArray

    init {
        val file = ByteBuffer.wrap(data)
        require(file.int == 0x4A524431) { "not a road file" }
        val nodes = file.int
        val edges = file.int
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
            val count = file.short.toInt()
            if (used + count * 2 > points.size) points = points.copyOf(maxOf(points.size * 2, used + count * 2))
            repeat(count * 2) { points[used++] = file.int }
            shapeAt[e + 1] = used
        }
        shape = points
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

    private fun meters(a: Int, lat: Double, lon: Double) = PlaceSearch.meters(lats[a] / 1e6, lons[a] / 1e6, lat, lon)

    /** The closest junction a walker or driver can really get out from. */
    private fun nearest(lat: Double, lon: Double, how: Travel): Int? {
        val bit = if (how == Travel.Walk) 1 else 2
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

    /** The quickest way (A*), or null when either end is off the map or there is no way through. */
    fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, how: Travel): Way? {
        val start = nearest(fromLat, fromLon, how) ?: return null
        val end = nearest(toLat, toLon, how) ?: return null
        val cost = DoubleArray(lats.size) { Double.MAX_VALUE }
        val came = IntArray(lats.size) { -1 }
        val done = BooleanArray(lats.size)
        val top = if (how == Travel.Walk) WALK_SPEED else FASTEST
        val endLat = lats[end] / 1e6
        val endLon = lons[end] / 1e6
        val open = PriorityQueue<Pair<Double, Int>>(64) { a, b -> a.first.compareTo(b.first) }
        cost[start] = 0.0
        open.add(0.0 to start)
        while (open.isNotEmpty()) {
            val at = open.poll()!!.second
            if (at == end) return way(start, end, came, cost[end])
            if (done[at]) continue
            done[at] = true
            for (i in first[at] until first[at + 1]) {
                val e = links[i]
                val forward = from[e] == at
                val next = if (forward) to[e] else from[e]
                val allowed = if (how == Travel.Walk) 1 else if (forward) 2 else 4
                if (flags[e].toInt() and allowed == 0) continue
                val speed = if (how == Travel.Walk) WALK_SPEED else kmh[e] / 3.6
                val total = cost[at] + length[e] / speed
                if (total < cost[next]) {
                    cost[next] = total
                    came[next] = e
                    open.add(total + meters(next, endLat, endLon) / top to next)
                }
            }
        }
        return null
    }

    private fun way(start: Int, end: Int, came: IntArray, seconds: Double): Way {
        val line = ArrayList<Double>()
        var meters = 0.0
        var at = end
        fun add(lat: Int, lon: Int) {
            line.add(lat / 1e6)
            line.add(lon / 1e6)
        }
        add(lats[end], lons[end])
        while (at != start) {
            val e = came[at]
            meters += length[e]
            val backwards = to[e] == at
            val pairs = shapeAt[e] until shapeAt[e + 1] step 2
            for (p in if (backwards) pairs.reversed() else pairs) add(shape[p], shape[p + 1])
            at = if (backwards) from[e] else to[e]
            add(lats[at], lons[at])
        }
        // Collected from the end; turn the pairs round.
        val ordered = DoubleArray(line.size)
        for (i in 0 until line.size step 2) {
            ordered[i] = line[line.size - 2 - i]
            ordered[i + 1] = line[line.size - 1 - i]
        }
        return Way(meters, seconds, ordered)
    }
}
