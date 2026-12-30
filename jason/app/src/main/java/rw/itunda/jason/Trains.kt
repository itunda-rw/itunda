package rw.itunda.jason

import android.content.Context
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Trains between cities, from where someone is to where they are going. */
object Trains {
    /** Closer than this is a subway or road trip. */
    private const val FAR = 50_000.0
    private const val WITHIN = 60_000.0

    @Volatile private var loaded: Intercity? = null
    @Volatile private var points: Map<String, Pair<Double, Double>> = emptyMap()

    fun far(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double) = PlaceSearch.meters(fromLat, fromLon, toLat, toLon) > FAR

    private fun rail(context: Context): Intercity {
        val rail = loaded ?: context.assets.open("intercity.bin").use { Intercity(it) }.also { loaded = it }
        if (points.isEmpty()) {
            points = Intercity.place(rail.stations.associateWith { PlaceSearch.stations(context, it) }, rail.neighbours())
        }
        return rail
    }

    /** The last trains, setting out after [now], that still get there by [by]. Call off the main thread. */
    fun arrivingBy(context: Context, fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, by: LocalDateTime, now: LocalDateTime): Journey? {
        if (!far(fromLat, fromLon, toLat, toLon)) return null
        val rail = rail(context)
        val access = near(context, fromLat, fromLon)
        val egress = near(context, toLat, toLon)
        return lastBy(by, now) { rail.journeys(access, egress, it) }
    }

    /** Call off the main thread. Empty for a short trip, without the map, or with no station in reach. */
    fun journeys(context: Context, fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, now: LocalDateTime = LocalDateTime.now()): List<Journey> {
        if (!far(fromLat, fromLon, toLat, toLon)) return emptyList()
        val rail = rail(context)
        return rail.journeys(near(context, fromLat, fromLon), near(context, toLat, toLon), now)
    }

    /** Stations in reach of a point, with the minutes each is away. */
    private fun near(context: Context, lat: Double, lon: Double): Map<String, Int> {
        val close = points.mapValues { PlaceSearch.meters(lat, lon, it.value.first, it.value.second) }
            .filterValues { it <= WITHIN }.entries.sortedBy { it.value }
        val minutes = close.associate { (name, meters) ->
            val seconds = if (meters < 1_500) meters * 1.3 / 1.2 else 600 + meters * 1.3 / 7.0
            name to (seconds / 60).roundToInt()
        }.toMutableMap()
        // The subway's own timetable knows better than a guess, for the big stations of a city.
        val subway = runCatching { Transit.subway(context) }.getOrNull() ?: return minutes
        BIG.filter { it in minutes && close.first { e -> e.key == it }.value > 1_500 }.take(4).forEach { name ->
            val point = points.getValue(name)
            subway.ways(context, lat, lon, point.first, point.second).firstOrNull()?.let { minutes[name] = (it.door / 60).roundToInt() }
        }
        return minutes
    }

    private val BIG = listOf("서울", "용산", "수서", "청량리", "광명", "수원", "부산", "동대구", "대전", "광주송정", "부전", "동탄", "영등포", "행신")
}

/** The latest of the journeys [ask] offers that arrives by [by], looking back half a day but not before [now]. */
fun lastBy(by: LocalDateTime, now: LocalDateTime, ask: (LocalDateTime) -> List<Journey>): Journey? {
    var from = maxOf(now, by.minusHours(12))
    var best: Journey? = null
    for (round in 0 until 60) {
        val later = ask(from).filter { it.arrive <= by }.maxByOrNull { it.leave } ?: break
        if (best != null && later.leave <= best.leave) break
        best = later
        from = later.leave
    }
    return best
}

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

fun railClock(time: LocalDateTime): String = time.format(HOUR)

fun railLine(leg: RailLeg) = "${leg.kind} ${leg.number}  ${leg.from} ${railClock(leg.leaves)} → ${leg.to} ${railClock(leg.arrives)}"

/** A journey said in the chat. */
fun railWords(to: String, journey: Journey, korean: Boolean, now: LocalDateTime = LocalDateTime.now()): String {
    val day = if (journey.leave.toLocalDate() == now.toLocalDate()) "" else if (korean) "내일 " else "tomorrow "
    val head = if (korean) "${to}까지 기차로 ${duration(journey.seconds, true)} 정도야. ${day}${railClock(journey.leave)}쯤 출발해."
    else "About ${duration(journey.seconds, false)} to $to by train. Set out around $day${railClock(journey.leave)}."
    return head + "\n" + journey.legs.joinToString("\n", transform = ::railLine)
}
