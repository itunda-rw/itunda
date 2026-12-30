package rw.itunda.jason

import android.content.Context
import java.time.LocalDateTime

private const val WALKABLE = 900.0 // nearer stations are walked to
private const val FEEDER = 8_000.0 // no bus ride to a station longer than this
private const val TRIED = 16 // stations asked for a bus, nearest first
private const val KEPT = 6 // of those, asked for the trains
private const val FIND_PLATFORM = 60.0
private const val WORTH_IT = 420.0 // seconds a mix has to save over staying on one kind

/** The trip with the two places it runs between, so that the walks at its ends can be drawn. */
fun Trip.between(from: Stop?, to: Stop?) = copy(
    rides = rides.mapIndexed { i, ride -> ride.copy(start = from.takeIf { i == 0 }, end = to.takeIf { i == rides.lastIndex }) },
)

/** Bus lines along the roads and the walks between, where the road file is to hand. */
fun onRoads(context: Context, rides: List<Ride>): List<Ride> {
    val router = runCatching { Directions.router(context) }.getOrNull() ?: return rides
    fun walk(a: Stop, b: Stop): DoubleArray? {
        if (PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon) < 30) return null
        val way = router.route(a.lat, a.lon, b.lat, b.lon, By.Walk)?.line ?: DoubleArray(0)
        return doubleArrayOf(a.lat, a.lon) + way + doubleArrayOf(b.lat, b.lon)
    }
    return rides.mapIndexed { i, ride ->
        val over = if (i > 0) rides[i - 1].stops.last() else ride.start
        ride.copy(
            path = if (ride.bus) router.along(ride.stops) else null,
            walks = listOfNotNull(over?.let { walk(it, ride.stops.first()) }, ride.end?.let { walk(ride.stops.last(), it) }),
        )
    }
}

/**
 * Trips by bus to a station then subway, or subway then bus. Offered only where they clearly beat the best
 * that either does alone, [alone] seconds from door to door.
 */
object Mixed {
    fun find(
        bus: Bus, subway: Subway, timetable: Timetable?, fromLat: Double, fromLon: Double, toLat: Double, toLon: Double,
        at: LocalDateTime, alone: Double,
    ): List<Trip> {
        val stations = subway.served().map { it.first }
        fun around(lat: Double, lon: Double) = stations.map { it to PlaceSearch.meters(it.lat, it.lon, lat, lon) }
            .filter { it.second in WALKABLE..FEEDER }.sortedBy { it.second }.take(TRIED).map { it.first }
        fun timed(trip: Trip) = timetable?.apply(trip, at) ?: trip.copy(seconds = total(trip))

        // Bus first. Of the stations a bus reaches, those that leave the least still to go.
        val first = around(fromLat, fromLon).mapNotNull { station ->
            bus.direct(fromLat, fromLon, station.lat, station.lon, 1, at).firstOrNull()?.let { station to it }
        }.sortedBy { (station, ride) -> ride.seconds + PlaceSearch.meters(station.lat, station.lon, toLat, toLon) / 10 }.take(KEPT)
            .mapNotNull { (station, feed) ->
                val train = subway.route(station.lat, station.lon, toLat, toLon) ?: return@mapNotNull null
                val over = train.rides.first().copy(change = feed.walkFrom / WALK + FIND_PLATFORM)
                timed(Trip(0.0, feed.rides + over + train.rides.drop(1), feed.walkTo, train.walkFrom, exitOut = train.exitOut))
            }

        // Subway first, then a bus for the last stretch, asked for at about the time they would get off.
        val last = around(toLat, toLon)
            .sortedBy { PlaceSearch.meters(it.lat, it.lon, fromLat, fromLon) }.take(KEPT)
            .mapNotNull { station ->
                val train = subway.route(fromLat, fromLon, station.lat, station.lon) ?: return@mapNotNull null
                val off = train.seconds
                val feed = bus.direct(station.lat, station.lon, toLat, toLon, 1, at.plusSeconds(off.toLong())).firstOrNull()
                    ?: return@mapNotNull null
                val onto = feed.rides.first().copy(change = feed.walkTo / WALK)
                timed(Trip(0.0, train.rides + onto, train.walkTo, feed.walkFrom, exitIn = train.exitIn))
            }

        return (first + last)
            .filter { (timetable == null || !trainsOver(it)) && it.door < alone - WORTH_IT }
            .sortedBy { it.door }
            .distinctBy { trip -> trip.rides.joinToString { it.line } }
            .take(2)
    }

    private fun total(trip: Trip) = timed(trip).last().leaves + trip.walkFrom / WALK
}
