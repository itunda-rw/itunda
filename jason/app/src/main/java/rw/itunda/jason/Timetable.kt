package rw.itunda.jason

import android.content.Context
import java.io.InputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream

/** One train's day: where it calls and at which minute, counted from midnight and past 24:00. */
private class Train(val line: String, val days: Int, val express: Boolean, val stops: IntArray, val times: IntArray)

/** A scheduled departure from a station: minutes from now, where the train ends, and which way it leaves. */
data class Departure(val line: String, val toward: String, val last: String, val time: Int, val express: Boolean)

/** A direction's first and last departures of the day. */
data class Ends(val line: String, val toward: String, val first: LocalTime, val last: LocalTime)

private const val NIGHT_ENDS = 3 * 60
private const val SATURDAY = 2
private const val HOLIDAY = 4

/** Holidays on the same date every year. The lunar ones and make-up days are not known here. */
private val HOLIDAYS = setOf("1-1", "3-1", "5-5", "6-6", "8-15", "10-3", "10-9", "12-25")

/** 0 a weekday, 1 a Saturday, 2 a Sunday or fixed holiday. */
internal fun dayType(date: LocalDate) = when {
    date.dayOfWeek == DayOfWeek.SUNDAY || "${date.monthValue}-${date.dayOfMonth}" in HOLIDAYS -> 2
    date.dayOfWeek == DayOfWeek.SATURDAY -> 1
    else -> 0
}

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
            // A few trains starting after midnight are filed from 00:00; they belong to the end of the day before.
            if (times.first() < NIGHT_ENDS) for (i in times.indices) times[i] += 24 * 60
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

    private fun dayOf(date: LocalDate) = listOf(1, SATURDAY, HOLIDAY)[dayType(date)]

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

    /** The next [count] trains of [line] at [from] that go on to [to]. */
    fun upcoming(line: String, from: String, to: String, now: LocalDateTime, count: Int = 3): List<Departure> {
        val key = key(line) ?: return emptyList()
        val start = index[plain(from)] ?: return emptyList()
        val end = index[plain(to)] ?: return emptyList()
        val (day, minute) = serviceDay(now)
        val coming = calls[start].orEmpty()
            .filter { (train, at) ->
                train.line == key && train.days and day != 0 && train.times[at] >= minute &&
                    (at + 1 until train.stops.size).any { train.stops[it] == end }
            }
            .map { (train, at) ->
                Departure(key, names[train.stops[at + 1]], names[train.stops.last()], train.times[at] - minute, train.express)
            }
            .sortedBy { it.time }
        // A train that runs through from Korail's track is listed by both companies.
        val kept = ArrayList<Departure>()
        for (d in coming) {
            if (kept.none { d.time - it.time <= 1 && d.last == it.last }) kept.add(d)
            if (kept.size == count) break
        }
        return kept
    }

    /**
     * The way that gets there first by the timetable (a change has to save a little to be worth it), then
     * one with fewer changes if there is one. A leg whose trains are over for the day counts against a way.
     */
    fun choose(candidates: List<Trip>, now: LocalDateTime): List<Trip> {
        val timed = candidates.map { apply(it, now) }
        fun cost(trip: Trip) = trip.seconds + MARGIN * (trip.rides.size - 1) +
            3_600.0 * trip.rides.count { !it.scheduled && key(it.line) != null }
        val best = timed.minByOrNull(::cost) ?: return emptyList()
        val easy = timed.filter { it.rides.size < best.rides.size }.minWithOrNull(compareBy<Trip> { it.rides.size }.thenBy(::cost))
        return listOfNotNull(best, easy)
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

    /** The first and last train from a station in every direction, on the service day of [now]. */
    fun firstLast(station: String, now: LocalDateTime): List<Ends> {
        val here = index[plain(station)] ?: return emptyList()
        val (day, _) = serviceDay(now)
        return calls[here].orEmpty()
            .filter { (train, at) -> train.days and day != 0 && at + 1 < train.stops.size }
            .groupBy({ (train, at) -> train.line to names[train.stops[at + 1]] }, { (train, at) -> train.times[at] })
            .toSortedMap(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
            .map { (way, times) -> Ends(way.first, way.second, clock(times.min()), clock(times.max())) }
    }

    private fun clock(minute: Int) = LocalTime.MIN.plusMinutes(minute.toLong())

    /**
     * The first leg of [trip], timed from [at], that rides the last train of its day: the line and when that
     * train leaves. Null when every leg has a later one, or is not in the timetable.
     */
    fun lastLeg(trip: Trip, at: LocalDateTime): Pair<String, LocalDateTime>? = timed(trip).firstNotNullOfOrNull { leg ->
        if (!leg.ride.scheduled) return@firstNotNullOfOrNull null
        val boards = at.plusSeconds(leg.boards.toLong())
        val later = next(leg.ride.line, leg.ride.stops.first().name, leg.ride.stops.last().name, boards.plusMinutes(1))
        if (later == null) leg.ride.line to boards else null
    }

    /** The trip with each train's real wait and ride from [now]; a leg it does not know keeps its estimate. */
    fun apply(trip: Trip, now: LocalDateTime): Trip {
        var clock = trip.walkTo / WALK
        val rides = trip.rides.mapIndexed { i, ride ->
            if (i > 0) clock += ride.change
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

/** The ways by subway, picked by the timetable as of now. */
fun Subway.ways(
    context: Context, fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, at: LocalDateTime = LocalDateTime.now(),
): List<Trip> =
    Timetable.of(context)?.choose(candidates(fromLat, fromLon, toLat, toLon), at)
        ?: choices(fromLat, fromLon, toLat, toLon)

/** The warning for a trip that depends on a last train. */
fun lastWords(leg: Pair<String, LocalDateTime>) =
    "${leg.first} ${leg.second.format(DateTimeFormatter.ofPattern("HH:mm"))} 열차가 막차야. 놓치지 마."
