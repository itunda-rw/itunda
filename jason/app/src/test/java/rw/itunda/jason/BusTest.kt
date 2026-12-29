package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BusTest {
    // Five stops in a row, about 440 m apart.
    private val stops = (0..4).map { Stop("s$it", 37.5, 127.0 + it * 0.005) }
    private val bus = Bus(stops, listOf(BusRoute("341", "", listOf(0, 1, 2, 3, 4))))

    @Test fun ridesOneWayOnly() {
        val trip = bus.direct(37.5, 127.0, 37.5, 127.02).single()
        assertEquals("341", trip.rides.single().line)
        assertEquals("s0", trip.rides.single().stops.first().name)
        assertEquals("s4", trip.rides.single().stops.last().name)
        assertTrue(bus.direct(37.5, 127.02, 37.5, 127.0).isEmpty())
    }

    @Test fun aStopListsWhatLeavesIt() {
        assertEquals(listOf("341"), bus.from(37.5, 127.005).map { it.line })
        // Nothing leaves from the end of the line.
        assertTrue(bus.from(37.5, 127.02).isEmpty())
    }

    @Test fun findsOnlyWhatIsOnScreen() {
        assertEquals(listOf("s1", "s2"), bus.inside(37.49, 127.004, 37.51, 127.011).map { it.name })
    }
}
