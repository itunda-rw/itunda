package rw.itunda.jason

import android.content.Context
import java.io.InputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream

/** One train's day: where it calls and at which minute, counted from midnight and past 24:00. */
private class Train(val line: String, val days: Int, val express: Boolean, val stops: IntArray, val times: IntArray)

/** A scheduled departure from a station: minutes from now, where the train ends, and which way it leaves. */
data class Departure(val line: String, val toward: String, val last: String, val time: Int, val express: Boolean)

private const val SATURDAY = 2
private const val HOLIDAY = 4

/** Holidays on the same date every year. The lunar ones and make-up days are not known here. */
private val HOLIDAYS = setOf("1-1", "3-1", "5-5", "6-6", "8-15", "10-3", "10-9", "12-25")

/**
 * The published train timetables (Seoul Metro lines 1-9 and Korail's lines around them), packed into the
 * app by tools/timetable.py. Scheduled times only: it knows nothing of delays.
 */
class Timetable(data: InputStream) {
    private val names: List<String>
    private val index: Map<String, Int>
    private val trains = ArrayList<Train>()

    /** For each station, the trains calling there as (train, position in its stops). */
    private val calls = HashMap<Int, MutableList<Pair<Train, Int>>>()

    init {
        val rows = GZIPInputStream(data).bufferedReader()
        names = rows.readLine().split('\t')
        index = names.withIndex().associate { it.value to it.index }
        rows.forEachLine { row ->
            val f = row.split('\t')
            if (f.size < 5) return@forEachLine
            val stops = f[3].split(',').map { it.toInt() }.toIntArray()
            var clock = 0
            val times = f[4].split(',').map { clock += it.toInt(); clock }.toIntArray()
            val train = Train(f[0], f[1].toInt(), f[2] == "1", stops, times)
            trains.add(train)
            stops.forEachIndexed { at, station -> calls.getOrPut(station) { ArrayList() }.add(train to at) }
        }
    }

    /** The service day a moment belongs to (it ends at 3 in the morning), and its minute of that day. */
    private fun serviceDay(now: LocalDateTime): Pair<Int, Int> {
        val date = now.minusHours(3).toLocalDate()
        val minute = ChronoUnit.MINUTES.between(date.atStartOfDay(), now).toInt()
        return dayOf(date) to minute
    }

    private fun dayOf(date: LocalDate) = when {
        date.dayOfWeek == DayOfWeek.SUNDAY || "${date.monthValue}-${date.dayOfMonth}" in HOLIDAYS -> HOLIDAY
        date.dayOfWeek == DayOfWeek.SATURDAY -> SATURDAY
        else -> 1
    }

    /**
     * The first arrival at [to] by a train of [line] leaving [from] at [now] or later: minutes from now until
     * it leaves and until it arrives. Null when the timetable has no such train today.
     */
    fun next(line: String, from: String, to: String, now: LocalDateTime): Pair<Int, Int>? {
        val key = key(line) ?: return null
        val start = index[plain(from)] ?: return null
        val end = index[plain(to)] ?: return null
        val (day, minute) = serviceDay(now)
        var best: Pair<Int, Int>? = null
        for ((train, at) in calls[start].orEmpty()) {
            if (train.line != key || train.days and day == 0 || train.times[at] < minute) continue
            val there = (at + 1 until train.stops.size).firstOrNull { train.stops[it] == end } ?: continue
            val found = train.times[at] - minute to train.times[there] - minute
            // The earliest arrival, so that the short way round a loop wins over the long one.
            if (best == null || found.second < best.second) best = found
        }
        return best
    }

    /** The next [each] departures from a station in every direction of every line. */
    fun departures(station: String, now: LocalDateTime, each: Int = 2): List<Departure> {
        val here = index[plain(station)] ?: return emptyList()
        val (day, minute) = serviceDay(now)
        val coming = calls[here].orEmpty()
            .filter { (train, at) -> train.days and day != 0 && at + 1 < train.stops.size && train.times[at] >= minute }
            .map { (train, at) ->
                Departure(train.line, names[train.stops[at + 1]], names[train.stops.last()], train.times[at] - minute, train.express)
            }
        return coming.groupBy { it.line to it.toward }.toSortedMap(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
            .values.flatMap { way ->
                // A train that runs through from Korail's track is listed by both companies.
                val kept = ArrayList<Departure>()
                for (d in way.sortedBy { it.time }) {
                    if (kept.none { d.time - it.time <= 1 }) kept.add(d)
                    if (kept.size == each) break
                }
                kept
            }
    }

    /** The trip with each train's real wait and ride from [now]; a leg it does not know keeps its estimate. */
    fun apply(trip: Trip, now: LocalDateTime): Trip {
        var clock = trip.walkTo / WALK
        val rides = trip.rides.mapIndexed { i, ride ->
            if (i > 0) clock += CHANGE
            val there = now.plusSeconds(clock.toLong())
            // The first whole minute at or after they reach the platform.
            val ready = there.truncatedTo(ChronoUnit.MINUTES).let { if (it < there) it.plusMinutes(1) else it }
            val found = next(ride.line, ride.stops.first().name, ride.stops.last().name, ready)
            val timed = if (found == null) ride else {
                val gap = ChronoUnit.SECONDS.between(now, ready) - clock
                ride.copy(wait = gap + found.first * 60.0, seconds = (found.second - found.first) * 60.0, scheduled = true)
            }
            clock += timed.wait + timed.seconds
            timed
        }
        return trip.copy(rides = rides, seconds = clock + trip.walkFrom / WALK)
    }

    companion object {
        @Volatile private var loaded: Timetable? = null

        /** Call off the main thread: the first time reads the whole file. */
        fun of(context: Context): Timetable? = loaded ?: synchronized(this) {
            loaded ?: runCatching { context.assets.open("timetable.bin").use { Timetable(it) } }.getOrNull()?.also { loaded = it }
        }

        /** The same as plain() in tools/timetable.py. */
        fun plain(name: String): String {
            val bare = name.replace(Regex("\\(.*?\\)"), "").replace(" ", "")
            return if (bare.length > 2 && bare.endsWith("역")) bare.dropLast(1) else bare
        }

        /** The timetable's name for a line as the map calls it; null for lines it does not cover. */
        fun key(line: String): String? = Regex("^([1-9])호선").find(line)?.groupValues?.get(1)
            ?: listOf("수인" to "수인분당", "경의" to "경의중앙", "경춘" to "경춘", "경강" to "경강", "서해" to "서해", "동해" to "동해")
                .firstOrNull { it.first in line }?.second

        /** And back again, for showing. */
        fun label(key: String) = when (key) {
            "수인분당" -> "수인·분당선"
            "경의중앙" -> "경의·중앙선"
            else -> if (key.length == 1) "${key}호선" else "${key}선"
        }
    }
}

/** Both choices by the timetable. "Fewest changes" is only worth offering while the other is quicker. */
fun List<Trip>.onTimes(context: Context): List<Trip> = quickest(map { it.onTime(context) })

internal fun quickest(trips: List<Trip>): List<Trip> =
    if (trips.size == 2 && trips[1].seconds <= trips[0].seconds) listOf(trips[1]) else trips

/** This trip by the timetable as of now, where there is one. */
fun Trip.onTime(context: Context): Trip = Timetable.of(context)?.apply(this, LocalDateTime.now()) ?: this
