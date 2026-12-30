package rw.itunda.jason

private const val AT_BUS_STOP = 120.0 // metres
private const val AT_STATION = 300.0
private const val NO_FIX = 45_000L // this long without a match underground and the timetable stands in

/** What to show now: a headline, a line under it, words to say once, and whether to buzz. */
data class Cue(val title: String, val detail: String, val say: String? = null, val buzz: Boolean = false, val done: Boolean = false)

/**
 * Rides along with a journey: which leg they are on and how many stops are left, so as to say when to get
 * off. Positions move it on; underground, where there are none, the time since setting out does.
 */
class RideGuide(private val trip: Trip, private val started: Long, private val korean: Boolean = true) {
    private var leg = 0
    /** The last stop of this leg they were at; -1 before reaching where it starts. */
    private var stop = -1
    private var maybe = -1
    private var fixed = started
    private var estimated = false
    private val spoken = HashSet<String>()
    private val times = timed(trip)

    fun at(lat: Double, lon: Double, now: Long): Cue {
        val ride = trip.rides.getOrNull(leg) ?: return cue()
        val reach = if (ride.bus) AT_BUS_STOP else AT_STATION
        val found = (maxOf(stop, 0)..ride.stops.lastIndex)
            .map { it to PlaceSearch.meters(lat, lon, ride.stops[it].lat, ride.stops[it].lon) }
            .filter { it.second <= reach }.minByOrNull { it.second }?.first
        if (found != null) {
            // Walking to the first stop may pass a later one: that counts only once they are seen to move on from it.
            if (stop >= 0 || found == 0 || (maybe in 1 until found)) {
                fixed = now
                estimated = false
                reached(found)
            } else {
                maybe = found
            }
        }
        val away = if (stop < 0) PlaceSearch.meters(lat, lon, ride.stops[0].lat, ride.stops[0].lon) else null
        return cue(if (leg < trip.rides.size && trip.rides[leg] === ride) away else null)
    }

    /** Called now and then: trains run underground, so their stops are counted off by the clock. */
    fun tick(now: Long): Cue {
        val ride = trip.rides.getOrNull(leg)
        if (ride != null && !ride.bus && now - fixed > NO_FIX) {
            val time = times[leg]
            val gone = (now - started) / 1000.0 - time.boards
            if (gone > 0) {
                val guess = (gone / (time.leaves - time.boards).coerceAtLeast(1.0) * ride.count).toInt().coerceAtMost(ride.count)
                if (guess > stop) {
                    estimated = true
                    reached(guess)
                }
            }
        }
        return cue()
    }

    private fun reached(index: Int) {
        stop = index
        if (index >= trip.rides[leg].stops.lastIndex) {
            leg++
            stop = -1
            maybe = -1
        }
    }

    private fun once(key: String, words: String) = words.takeIf { spoken.add(key) }

    private fun name(ride: Ride, stop: Stop) = if (ride.bus || !korean) stop.name else "${stop.name}역"

    fun cue(away: Double? = null): Cue {
        val ride = trip.rides.getOrNull(leg) ?: run {
            val words = if (korean) "여기서 내려. 이제 걸어가면 돼" else "Get off here and walk the rest"
            return Cue(words, MapActivity.distance(trip.walkFrom), once("done", words), buzz = "buzzed" !in spoken && spoken.add("buzzed"), done = true)
        }
        val on = name(ride, ride.stops.first())
        val off = name(ride, ride.stops.last())
        val number = ride.said
        val guess = if (estimated) (if (korean) "  ·  시간표로 어림" else "  ·  by the clock") else ""
        if (stop <= 0) {
            val change = if (leg == 0) "" else if (korean) "내려서 " else "Then: "
            val title = if (korean) "$change${on}에서 $number 타" else "${change}take $number at $on"
            val far = away?.let { "${MapActivity.distance(it)}  ·  " }.orEmpty()
            val detail = if (korean) "$far${ride.count}정거장 가서 $off 하차" else "$far${ride.count} stops to $off"
            return Cue(title, detail + guess, once("board$leg", title), buzz = leg > 0 && spoken.add("change$leg"))
        }
        val left = ride.stops.lastIndex - stop
        val title = when {
            left == 1 -> if (korean) "다음에 내려!" else "Get off at the next stop!"
            else -> if (korean) "${left}정거장 남았어" else "$left stops to go"
        }
        val detail = (if (korean) "$number  ·  $off 하차" else "$number  ·  off at $off") + guess
        val say = when (left) {
            1 -> once("next$leg", if (korean) "다음에 내려. $off" else "Next stop, $off")
            2 -> once("two$leg", if (korean) "두 정거장 뒤에 내려" else "Two stops to go")
            else -> null
        }
        return Cue(title, detail, say, buzz = left == 1 && say != null)
    }
}
