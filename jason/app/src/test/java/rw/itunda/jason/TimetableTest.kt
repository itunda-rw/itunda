package rw.itunda.jason

import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against the real packed file, at 모란 on an ordinary Wednesday. */
class TimetableTest {
    private val timetable = File("src/main/assets/timetable.bin").inputStream().use { Timetable(it) }
    private val morning = LocalDateTime.of(2026, 12, 30, 7, 45)

    @Test fun knowsBothLinesAtMoran() {
        val coming = timetable.departures("모란역", morning)
        assertEquals(setOf("8" to "수진", "수인분당" to "야탑", "수인분당" to "태평"), coming.map { it.line to it.toward }.toSet())
        assertTrue(coming.all { it.time in 0..30 })
    }

    @Test fun findsTheNextTrainToAStation() {
        val (leaves, arrives) = timetable.next("수인·분당선", "모란", "왕십리", morning)!!
        assertTrue(leaves in 0..10)
        assertTrue(arrives - leaves in 25..45)
        assertNull(timetable.next("신분당선", "판교", "강남", morning))
    }

    @Test fun findsTheShortWayRoundTheLoop() {
        val (leaves, arrives) = timetable.next("2호선", "시청", "충정로", morning)!!
        assertTrue(arrives - leaves < 10)
    }

    @Test fun waitsForTheFirstTrainInTheNight() {
        val (leaves, _) = timetable.next("8호선", "모란", "잠실", LocalDateTime.of(2026, 12, 30, 3, 30))!!
        assertTrue(leaves > 60)
    }

    @Test fun putsRealWaitsIntoATrip() {
        val stops = listOf("모란", "왕십리").map { Stop(it, 37.4, 127.1) }
        val trip = timetable.apply(Trip(0.0, listOf(Ride("수인·분당선", "#000000", stops, 100.0)), 60.0, 0.0), morning)
        val ride = trip.rides.single()
        assertTrue(ride.scheduled)
        val boards = morning.plusSeconds(timed(trip).single().boards.toLong())
        assertEquals(0, boards.second)
        assertEquals(60.0 / WALK + ride.wait + ride.seconds, trip.seconds, 0.1)
    }

    @Test fun dropsABestRouteThatIsNotQuickest() {
        fun trip(seconds: Double) = Trip(seconds, emptyList(), 0.0, 0.0)
        assertEquals(listOf(trip(90.0)), quickest(listOf(trip(100.0), trip(90.0))))
        assertEquals(2, quickest(listOf(trip(90.0), trip(100.0))).size)
    }

    @Test fun matchesTheMapsNames() {
        assertEquals("서울", Timetable.plain("서울역"))
        assertEquals("총신대입구", Timetable.plain("총신대입구(이수)"))
        assertEquals("2", Timetable.key("2호선 성수지선"))
        assertNull(Timetable.key("대구 1호선"))
    }
}
