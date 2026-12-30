package rw.itunda.jason

import android.content.Context
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/* "To be there by three, when do I leave?" for the route screen and for the chat. */

private const val TRANSIT_TAB = 0
private const val CAR_TAB = 1
private const val WALK_TAB = 2
private const val BUS_TAB = 3 // the same numbers as the route screen's tabs
private const val SHORT_WALK = 30 * 60.0

/** Every way to a place timed to arrive by a moment. [departs] has when to set off, by tab, for those that still can. */
data class Arrivals(
    val departs: Map<Int, LocalDateTime>,
    val ways: Map<By, Way>,
    val rail: List<Journey>,
    val metro: List<Trip>,
    val buses: List<Trip>,
)

/** Only the ways that, set out on at [off], are there [by] then; all of them when none can be. */
private fun inTime(ways: List<Trip>, off: LocalDateTime?, by: LocalDateTime) =
    if (off == null) ways else ways.filter { off.plusSeconds(it.seconds.toLong()) <= by }

/** Each way setting off as late as it can; one that cannot make it is timed from [now]. Call off the main thread. */
fun arrivals(context: Context, start: Pair<Double, Double>, goal: Spot, by: LocalDateTime, now: LocalDateTime): Arrivals {
    val off = HashMap<Int, LocalDateTime>()
    val found = runCatching {
        val router = Directions.router(context)
        By.entries.mapNotNull { how ->
            var way = router?.route(start.first, start.second, goal.lat, goal.lon, how) ?: return@mapNotNull null
            if (how == By.Drive) way = Traffic.slowed(context, way, start, by.minusSeconds(way.seconds.toLong()))
            val at = by.minusSeconds(way.seconds.toLong())
            if (at >= now) off[if (how == By.Drive) CAR_TAB else WALK_TAB] = at
            how to way
        }.toMap()
    }.getOrDefault(emptyMap())
    val long = runCatching { listOfNotNull(Trains.arrivingBy(context, start.first, start.second, goal.lat, goal.lon, by, now)) }.getOrDefault(emptyList())
    val metro = runCatching {
        fun ways(at: LocalDateTime) = Transit.subway(context)?.ways(context, start.first, start.second, goal.lat, goal.lon, at).orEmpty()
        val at = latestStart(by, now) { t -> ways(t).filterNot { trainsOver(it) }.minOfOrNull { it.seconds } }
        if (at != null) off[TRANSIT_TAB] = at
        inTime(ways(at ?: now), at, by)
    }.getOrDefault(emptyList())
    long.firstOrNull()?.let { off[TRANSIT_TAB] = it.leave }
    val bus = runCatching {
        val lines = BusData.bus(context)!!
        fun ways(at: LocalDateTime) = lines.journeys(start.first, start.second, goal.lat, goal.lon, at)
        val at = latestStart(by, now) { t -> ways(t).minOfOrNull { it.seconds } }
        if (at != null) off[BUS_TAB] = at
        val from = at ?: now
        val buses = ways(from)
        val mixed = runCatching {
            val alone = (metro + buses).minOfOrNull { it.door } ?: Double.MAX_VALUE
            Mixed.find(lines, Transit.subway(context)!!, Timetable.of(context), start.first, start.second, goal.lat, goal.lon, from, alone)
        }.getOrDefault(emptyList())
        inTime(buses + mixed, at, by).sortedBy { it.door }
    }.getOrDefault(emptyList())
    return Arrivals(off, found, long, metro, bus)
}

/** The moment meant: on the day said, else the next time the clock shows it. */
fun arrivalTime(time: LocalTime, day: Int?, now: LocalDateTime): LocalDateTime {
    if (day != null) return now.toLocalDate().plusDays(day.toLong()).atTime(time)
    return nextTime(time.hour, time.minute, now)
}

/** One way to go, as said in the chat. */
data class Option(val kind: String, val leave: LocalDateTime, val arrive: LocalDateTime, val detail: String = "")

/** The ways that make it, the first of each kind. A long walk is not worth saying. */
fun Arrivals.options(): List<Option> {
    fun trip(kind: String, tab: Int, trips: List<Trip>, unit: String): Option? {
        val off = departs[tab] ?: return null
        val best = trips.firstOrNull() ?: return null
        val lines = best.rides.joinToString(" → ") { if (it.bus) "${it.line}$unit" else it.line }
        return Option(kind, off.plusSeconds(best.hold.toLong()), off.plusSeconds(best.seconds.toLong()), lines)
    }
    fun road(kind: String, tab: Int, how: By, longest: Double = Double.MAX_VALUE): Option? {
        val off = departs[tab] ?: return null
        val way = ways[how]?.takeIf { it.seconds <= longest } ?: return null
        return Option(kind, off, off.plusSeconds(way.seconds.toLong()))
    }
    val train = rail.firstOrNull()?.let { journey -> Option("기차", journey.leave, journey.arrive, journey.legs.joinToString(" / ", transform = ::railLine)) }
    return listOfNotNull(
        train ?: trip("지하철", TRANSIT_TAB, metro, ""),
        trip("버스", BUS_TAB, buses, "번"),
        road("차", CAR_TAB, By.Drive),
        road("걸어서", WALK_TAB, By.Walk, SHORT_WALK),
    )
}

private val ENGLISH_KIND = mapOf("기차" to "Train", "지하철" to "Subway", "버스" to "Bus", "차" to "Car", "걸어서" to "Walking")
private val HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm")

fun arrivalWords(to: String, by: LocalDateTime, now: LocalDateTime, options: List<Option>, korean: Boolean): String {
    val ahead = (by.toLocalDate().toEpochDay() - now.toLocalDate().toEpochDay()).toInt()
    val day = if (korean) listOf("오늘", "내일", "모레").getOrElse(ahead) { "" } else listOf("today", "tomorrow", "the day after tomorrow").getOrElse(ahead) { "" }
    val time = by.format(HOUR_MINUTE)
    if (options.isEmpty()) {
        return if (korean) "$day ${time}까지 ${to}에 갈 수 있는 길이 없어. 이미 늦었거나, 거기까지 가는 길을 못 찾았어."
        else "I can't get you to $to by $time $day: it is too late, or I found no way there."
    }
    val lines = options.joinToString("\n") {
        val detail = if (it.detail.isEmpty()) "" else " (${it.detail})"
        if (korean) "${it.kind} ${it.leave.format(HOUR_MINUTE)} 출발 → ${it.arrive.format(HOUR_MINUTE)} 도착$detail"
        else "${ENGLISH_KIND[it.kind]}: leave ${it.leave.format(HOUR_MINUTE)}, arrive ${it.arrive.format(HOUR_MINUTE)}$detail"
    }
    return if (korean) "$day ${time}까지 ${to}에 가려면:\n$lines\n딱 맞춘 시간이니까 조금 일찍 나가."
    else "To be at $to by $time $day:\n$lines\nThose are the latest times, so give yourself a little spare."
}

private const val TO_GET_READY = 10L // minutes of warning before it is time to go

/**
 * A call to offer after saying when to leave: a little before the first way's time, or at that time when it
 * is too close for that. Null when there is no way, or it is time to go already.
 */
fun leaveCall(to: String, options: List<Option>, now: LocalDateTime, korean: Boolean): Action.Alarm? {
    val way = options.firstOrNull() ?: return null
    if (way.leave <= now.plusMinutes(1)) return null
    val at = way.leave.minusMinutes(TO_GET_READY).takeIf { it > now.plusMinutes(1) } ?: way.leave
    val leave = way.leave.format(HOUR_MINUTE)
    val ring = at.format(HOUR_MINUTE)
    val about = if (korean) "$to 갈 준비, $leave 출발" else "getting ready for $to, leaving at $leave"
    val asks = if (korean) "${way.kind}${if (way.kind == "걸어서") "" else "로"} 갈 거면 ${leave}에 나가면 돼. ${ring}에 전화해서 알려줄까?"
    else "${ENGLISH_KIND[way.kind]}: leave at $leave. Should I call you at $ring?"
    return Action.Alarm(at, about, asks = asks)
}
