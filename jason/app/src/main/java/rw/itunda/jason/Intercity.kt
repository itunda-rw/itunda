package rw.itunda.jason

import java.io.InputStream
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream

/** One train ride of a longer journey. */
data class RailLeg(val kind: String, val number: String, val from: String, val to: String, val leaves: LocalDateTime, val arrives: LocalDateTime, val stops: Int)

/** A way between cities: set out at [leave], be at the destination at [arrive]. */
data class Journey(val legs: List<RailLeg>, val leave: LocalDateTime, val arrive: LocalDateTime) {
    val seconds: Double get() = ChronoUnit.SECONDS.between(leave, arrive).toDouble()
}

private class Run(val kind: String, val number: String, val days: Int, val stops: IntArray, val arrive: IntArray, val depart: IntArray)

/** [at] is the train's stop it leaves from; [day] counts from today. */
private class Hop(val run: Int, val day: Int, val at: Int, val dep: Int, val arr: Int)

/** Korail's KTX and regular trains, packed by tools/intercity.py. */
class Intercity(packed: InputStream) {
    val stations: List<String>
    private val runs: List<Run>

    init {
        val lines = GZIPInputStream(packed).bufferedReader().readLines()
        stations = lines.first().split('\t')
        runs = lines.drop(1).filter { it.isNotEmpty() }.map { line ->
            val (kind, number, days, calls) = line.split('|')
            val stops = calls.split(' ').map { call -> call.split(':').map(String::toInt) }
            Run(kind, number, days.toInt(), IntArray(stops.size) { stops[it][0] }, IntArray(stops.size) { stops[it][1] }, IntArray(stops.size) { stops[it][2] })
        }
    }

    /** The stations next to each one on any train, to tell apart places that share a name. */
    fun neighbours(): Map<String, Set<String>> {
        val found = HashMap<String, HashSet<String>>()
        runs.forEach { run ->
            for (i in 1 until run.stops.size) {
                val a = stations[run.stops[i - 1]]
                val b = stations[run.stops[i]]
                found.getOrPut(a) { HashSet() }.add(b)
                found.getOrPut(b) { HashSet() }.add(a)
            }
        }
        return found
    }

    private fun hops(now: LocalDateTime): List<Hop> {
        val found = ArrayList<Hop>()
        // Yesterday's trains can still be running after midnight, and tonight may only leave tomorrow's.
        for (day in -1..1) {
            val bit = 1 shl (now.toLocalDate().plusDays(day.toLong()).dayOfWeek.value - 1)
            runs.forEachIndexed { r, run ->
                if (run.days and bit == 0) return@forEachIndexed
                for (i in 0 until run.stops.size - 1) {
                    found.add(Hop(r, day, i, day * 1440 + run.depart[i], day * 1440 + run.arrive[i + 1]))
                }
            }
        }
        found.sortWith(compareBy<Hop> { it.dep }.thenBy { it.arr })
        return found
    }

    /** The earliest arrival setting out at [start] (minutes from today's midnight). */
    private fun earliest(hops: List<Hop>, access: Map<Int, Int>, egress: Map<Int, Int>, start: Int, today: LocalDateTime): Journey? {
        val reached = IntArray(stations.size) { NEVER }
        val by = arrayOfNulls<Pair<Hop, Hop>>(stations.size)
        access.forEach { (station, minutes) -> reached[station] = start + minutes + PLATFORM }
        val aboard = HashMap<Long, Hop>()
        for (hop in hops) {
            if (hop.dep < start) continue
            val run = runs[hop.run]
            val from = run.stops[hop.at]
            val train = hop.run * 4L + hop.day + 1
            val boarded = aboard[train] ?: run {
                val ready = if (by[from] == null) reached[from] else reached[from] + CHANGE_TRAINS
                if (reached[from] == NEVER || ready > hop.dep) null else hop.also { aboard[train] = it }
            } ?: continue
            val to = run.stops[hop.at + 1]
            if (hop.arr < reached[to]) {
                reached[to] = hop.arr
                by[to] = boarded to hop
            }
        }
        var end = egress.keys.filter { by[it] != null }.minByOrNull { reached[it] + egress.getValue(it) } ?: return null
        val arrive = reached[end] + egress.getValue(end)
        val legs = ArrayList<RailLeg>()
        var first = end
        while (true) {
            val (board, last) = by[end] ?: break
            val run = runs[board.run]
            first = run.stops[board.at]
            legs.add(0, RailLeg(run.kind, run.number, stations[first], stations[end], today.plusMinutes(board.dep.toLong()), today.plusMinutes(last.arr.toLong()), last.at + 1 - board.at))
            end = first
            if (legs.size > 5) return null
        }
        val walk = access[first] ?: return null
        return Journey(legs, legs.first().leaves.minusMinutes((walk + PLATFORM).toLong()), today.plusMinutes(arrive.toLong()))
    }

    /**
     * The next few ways from the stations in [access] to those in [egress] (station name to minutes away),
     * each leaving as late as it can while still arriving as early.
     */
    fun journeys(access: Map<String, Int>, egress: Map<String, Int>, now: LocalDateTime, count: Int = 3): List<Journey> {
        fun index(map: Map<String, Int>) = map.entries.mapNotNull { (name, minutes) -> stations.indexOf(name).takeIf { it >= 0 }?.let { it to minutes } }.toMap()
        val from = index(access)
        val to = index(egress)
        if (from.isEmpty() || to.isEmpty()) return emptyList()
        val today = now.toLocalDate().atStartOfDay()
        val hops = hops(now)
        fun after(minute: Int) = earliest(hops, from, to, minute, today)
        fun minute(time: LocalDateTime) = ChronoUnit.MINUTES.between(today, time).toInt()
        val found = ArrayList<Journey>()
        var start = minute(now) + 1
        while (found.size < count) {
            var best = after(start) ?: break
            while (true) {
                val later = after(maxOf(start, minute(best.leave)) + 1) ?: break
                if (later.arrive > best.arrive || later.leave <= best.leave) break
                best = later
            }
            found.add(best)
            start = maxOf(start, minute(best.leave)) + 1
        }
        return found
    }

    companion object {
        private const val NEVER = Int.MAX_VALUE
        private const val PLATFORM = 3
        private const val CHANGE_TRAINS = 10

        /**
         * One point for each station. A name found in two towns (or a subway stop of the same name) is
         * settled by which point lies closest to a neighbouring station of the line.
         */
        fun place(candidates: Map<String, List<Pair<Double, Double>>>, neighbours: Map<String, Set<String>>): Map<String, Pair<Double, Double>> =
            candidates.filterValues { it.isNotEmpty() }.mapValues { (name, points) ->
                val near = neighbours[name].orEmpty().flatMap { candidates[it].orEmpty() }
                points.minBy { p -> near.minOfOrNull { PlaceSearch.meters(p.first, p.second, it.first, it.second) } ?: 0.0 }
            }
    }
}
