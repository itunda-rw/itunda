package rw.itunda.jason

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialBusTest {
    private val bus = File("src/main/assets/buses.bin").inputStream().use { officialBuses(it) }

    @Test fun holdsSeoulAndGyeonggi() {
        assertTrue("${bus.routes.size}", bus.routes.size > 4_000)
        assertTrue("${bus.stops.size}", bus.stops.size > 30_000)
        assertTrue(bus.from(37.4340667, 127.1301167).isNotEmpty())
    }

    @Test fun findsAWayByBusFromMoranToSeoulStation() {
        val found = bus.journeys(37.4340, 127.1300, 37.5547, 126.9707)
        found.forEach { trip -> println("${trip.seconds / 60} ${trip.rides.map { "${it.line} ${it.stops.first().name}-${it.stops.last().name}" }}") }
        assertTrue(found.isNotEmpty())
        assertTrue("${found.first().seconds}", found.first().seconds in 40 * 60.0..150 * 60.0)
    }

    @Test fun changesBusesWhereNoOneBusGoes() {
        // Three stops in a row on two routes that only meet in the middle.
        val stops = listOf(Stop("가", 37.0, 127.0), Stop("나", 37.05, 127.0), Stop("다", 37.1, 127.0))
        val small = Bus(stops, listOf(BusRoute("1", "", listOf(0, 1)), BusRoute("2", "", listOf(1, 2))))
        val trip = small.journeys(37.0, 127.0, 37.1, 127.0).single()
        assertEquals(listOf("1", "2"), trip.rides.map { it.line })
    }

    @Test fun keepsMapRoutesOnlyWhereNothingOfficialIs() {
        val official = Bus(listOf(Stop("가", 37.0, 127.0), Stop("나", 37.01, 127.0)), listOf(BusRoute("1", "", listOf(0, 1))))
        val map = Bus(
            listOf(Stop("가", 37.0, 127.0), Stop("나", 37.01, 127.0), Stop("부", 35.0, 129.0), Stop("산", 35.01, 129.0)),
            listOf(BusRoute("1", "", listOf(0, 1)), BusRoute("100", "", listOf(2, 3))),
        )
        assertEquals(listOf("1", "100"), withOthers(official, map).routes.map { it.number })
    }

    @Test fun offersOnlyNightBusesInTheSmallHours() {
        val at3 = java.time.LocalTime.of(3, 0)
        val noon = java.time.LocalTime.NOON
        val day = BusRoute("9400", "", listOf(0, 1))
        val night = BusRoute("N13", "", listOf(0, 1))
        assertTrue(!runsAt(day, at3) && runsAt(night, at3) && runsAt(day, noon))
        val stops = listOf(Stop("가", 37.0, 127.0), Stop("나", 37.05, 127.0))
        val small = Bus(stops, listOf(day))
        assertTrue(small.journeys(37.0, 127.0, 37.05, 127.0) { runsAt(it, at3) }.isEmpty())
        assertTrue(small.journeys(37.0, 127.0, 37.05, 127.0) { runsAt(it, noon) }.isNotEmpty())
    }
}
