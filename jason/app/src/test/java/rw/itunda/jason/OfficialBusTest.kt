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
        val date = java.time.LocalDate.of(2026, 12, 30)
        assertTrue(small.journeys(37.0, 127.0, 37.05, 127.0, date.atTime(at3)).isEmpty())
        assertTrue(small.journeys(37.0, 127.0, 37.05, 127.0, date.atTime(noon)).isNotEmpty())
    }

    @Test fun waitsByTheRoutesOwnHours() {
        // A weekday route every 20 minutes, 10 in rush hour, 05:00 to 00:30; none at weekends.
        val hours = Hours(spans("20,10,300,30;;"), spans("20,10,300,30;;"))
        val wednesday = java.time.LocalDate.of(2026, 12, 30)
        fun at(hour: Int, minute: Int, along: Double = 0.0) = hours.wait(wednesday.atTime(hour, minute), along, false)
        assertEquals(600.0, at(12, 0)!!, 0.0)
        assertEquals(300.0, at(8, 0)!!, 0.0)
        assertEquals(1200.0, at(4, 40)!!, 0.0) // the first bus
        assertEquals(null, at(3, 0))
        assertEquals(600.0, at(0, 20)!!, 0.0) // Tuesday's last buses, past midnight
        assertEquals(null, at(0, 45))
        assertEquals(600.0, at(0, 45, along = 1800.0)!!, 0.0) // half an hour down the line it has not passed yet
        assertEquals(null, hours.wait(java.time.LocalDate.of(2027, 1, 2).atTime(12, 0), 0.0, false))
    }

    @Test fun carriesTheOfficialHours() {
        val seoul = bus.routes.first { it.number == "0017" }
        assertEquals(Span(13, 0, 300, 1395), seoul.hours!!.up[0])
        // Seongnam's route 240: every 9 minutes on a weekday, 7 in rush hour, 05:00 to 23:00 from its start.
        assertTrue(bus.routes.any { it.number == "240" && it.hours?.up?.get(0) == Span(9, 7, 300, 1380) })
    }

    @Test fun tellsHowFarAlongEachStopOfARouteIs() {
        val stop = bus.stops[bus.near(37.4340, 127.1300).first()]
        val called = bus.board(stop.lat, stop.lon, java.time.LocalDateTime.of(2026, 12, 31, 12, 0)).first()
        assertEquals(called.ride.stops.size, called.along.size)
        assertEquals(0.0, called.along.first(), 0.0)
        assertEquals(called.ride.seconds, called.along.last(), 0.001)
        assertTrue(called.along.zipWithNext().all { (a, b) -> b >= a })
        assertEquals("여기", afterWords(0.0))
        assertEquals("3분", afterWords(170.0))
    }
}
