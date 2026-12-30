package rw.itunda.jason

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BusTimesTest {
    private val buses = File("src/main/assets/buses.bin")
    private val times = File("src/main/assets/bustimes.bin")

    @Test fun ridesTakeLongerAtRushHourThanAtNight() {
        val bus = officialBuses(buses.inputStream(), times.inputStream())
        val measured = bus.routes.filter { route -> (0 until route.stops.size - 1).count { route.times?.seconds(it, 0, 18) != null } > 40 }
        assertTrue("${measured.size} routes", measured.size > 300)
        var rush = 0.0
        var night = 0.0
        for (route in measured) for (hop in 0 until route.stops.size - 1) {
            val at18 = route.times!!.seconds(hop, 0, 18) ?: continue
            val at23 = route.times.seconds(hop, 0, 23) ?: continue
            rush += at18
            night += at23
        }
        assertTrue("$rush $night", rush > night * 1.15)
    }

    @Test fun theNumbersOfTheHoursAreSensible() {
        val route = BusTimes(times.inputStream()).route(-1, 3)
        assertEquals(null, route.seconds(0, 0, 8))
        assertTrue(route.slow(0, 18) > 1.0 && route.slow(0, 2) < 0.9)
    }
}
