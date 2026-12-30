package rw.itunda.jason

/** A stretch of a journey, for the coloured bar: seconds, and the line when it is on a train. */
data class Stretch(val seconds: Double, val ride: Ride?)

/** When each train is boarded and left, in seconds after setting off. */
data class Timed(val ride: Ride, val boards: Double, val leaves: Double)

fun timed(trip: Trip): List<Timed> {
    var clock = trip.walkTo / WALK
    return trip.rides.mapIndexed { i, ride ->
        if (i > 0) clock += ride.change
        clock += ride.wait
        Timed(ride, clock, clock + ride.seconds).also { clock = it.leaves }
    }
}

/** A bus goes by its number. */
val Ride.said get() = if (bus) "${line}번" else line

/** Walking at either end and each train; waiting and changing are what lies between them. */
fun stretches(trip: Trip): List<Stretch> =
    listOf(Stretch(trip.walkTo / WALK, null)) + trip.rides.map { Stretch(it.seconds, it) } + Stretch(trip.walkFrom / WALK, null)

/** Lines of the Seoul region that charge the ordinary fare. */
private val PLAIN_FARE = Regex("^[1-9]호선$|경의|수인|분당선|경춘|경강|서해")

/**
 * The adult card fare on Seoul's subway: 1,550 won to 10 km, 100 more for each 5 km to 50 km, then for
 * each 8 km. Null elsewhere, and on lines that charge extra, where guessing would mislead.
 */
fun fare(trip: Trip): Int? {
    val plain = trip.rides.all { ride ->
        PLAIN_FARE.containsMatchIn(ride.line) && !ride.line.startsWith("신분당") && ride.stops.all { it.lat > 36.7 && it.lon < 128.0 }
    }
    if (!plain) return null
    val km = trip.rides.sumOf { ride -> ride.stops.zipWithNext().sumOf { (a, b) -> PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) } } / 1000
    fun steps(over: Double, each: Double) = if (over <= 0) 0 else kotlin.math.ceil(over / each).toInt()
    return 1_550 + 100 * (steps(minOf(km, 50.0) - 10, 5.0) + steps(km - 50, 8.0))
}

/** A line the timetable covers has no train left for one of the legs, so the way shown cannot be taken now. */
fun trainsOver(trip: Trip) = trip.rides.any { !it.bus && !it.scheduled && Timetable.key(it.line) != null }

internal const val OVER = "지금은 열차가 끊긴 구간이 있어. 첫차 시간을 확인해줘."

/** When to set out, for a trip timed by the timetable. */
fun leaveWords(trip: Trip): String {
    val wait = (trip.hold / 60).toInt()
    return if (wait < 1) "지금 바로 출발해" else "${wait}분 뒤에 출발하면 돼"
}
