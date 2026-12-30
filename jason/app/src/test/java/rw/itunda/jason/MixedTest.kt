package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MixedTest {
    // A subway running north, and a bus from well west of it to its southern end.
    private val stations = (0..5).map { Stop("역$it", 37.0 + it * 0.03, 127.0) }
    private val subway = Subway(listOf(TransitLine("1호선", "#0052A4", stations)))
    private val home = Stop("집앞", 37.0, 126.95)
    private val bus = Bus(listOf(home, Stop("역앞", 37.0, 126.999)), listOf(BusRoute("7", "", listOf(0, 1))))
    private val noon = java.time.LocalDate.of(2026, 12, 30).atTime(12, 0)

    private fun find(alone: Double) = Mixed.find(bus, subway, null, home.lat, home.lon, stations[5].lat, stations[5].lon, noon, alone)

    @Test fun takesTheBusToTheStation() {
        val trip = find(Double.MAX_VALUE).first()
        assertEquals(listOf("7", "1호선"), trip.rides.map { it.line })
        assertTrue(trip.rides.first().bus && !trip.rides.last().bus)
        assertEquals(timed(trip).last().leaves + trip.walkFrom / WALK, trip.seconds, 1.0)
    }

    @Test fun staysQuietWhenItSavesLittle() {
        val best = find(Double.MAX_VALUE).first().door
        assertTrue(find(best + 60).isEmpty())
    }
}
