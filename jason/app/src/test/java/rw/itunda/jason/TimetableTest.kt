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

    @Test fun knowsTheFirstAndLastTrainAndWarnsOfTheLast() {
        val ends = timetable.firstLast("모란역", morning)
        assertEquals(3, ends.size)
        assertTrue(ends.all { it.first.hour in 5..6 })
        assertTrue(ends.all { it.last.hour >= 23 || it.last.hour <= 1 })
        val stops = listOf("모란", "왕십리").map { Stop(it, 37.4, 127.1) }
        val plain = Trip(0.0, listOf(Ride("수인·분당선", "#000000", stops, 100.0)), 60.0, 0.0)
        assertNull(timetable.lastLeg(timetable.apply(plain, morning), morning))
        // Find the last train there by trying later and later until there is none.
        var late = morning.withHour(21).withMinute(0)
        while (timetable.next("수인·분당선", "모란", "왕십리", late.plusMinutes(5)) != null) late = late.plusMinutes(1)
        val warned = timetable.lastLeg(timetable.apply(plain, late), late)!!
        assertEquals("수인·분당선", warned.first)
        assertTrue(lastWords(warned).contains("막차"))
    }

    @Test fun countsATrainAfterMidnightAsTheLastNotTheFirst() {
        assertTrue(timetable.firstLast("서울역", morning).all { it.first.hour >= 4 })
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

    private fun subway(line: String, vararg stops: String) =
        Ride(line, "#000000", stops.map { Stop(it, 37.4, 127.1) }, 1_500.0)

    @Test fun listsTheTrainsThatGoTheirWay() {
        val coming = timetable.upcoming("수인·분당선", "모란", "왕십리", morning)
        assertEquals(3, coming.size)
        assertEquals(coming.sortedBy { it.time }, coming)
        assertTrue(coming.all { it.toward == "태평" })
    }

    @Test fun picksByArrivalAndOffersFewerChanges() {
        val changing = Trip(0.0, listOf(subway("수인·분당선", "모란", "왕십리"), subway("2호선", "왕십리", "동대문역사문화공원")), 60.0, 0.0)
        val direct = Trip(0.0, listOf(subway("8호선", "모란", "잠실")), 60.0, 9_000.0)
        val ways = timetable.choose(listOf(direct, changing), morning)
        assertEquals(listOf(2, 1), ways.map { it.rides.size })
    }

    @Test fun letsThemStayUntilTheTrainIsNear() {
        val trip = timetable.apply(Trip(0.0, listOf(subway("수인·분당선", "모란", "왕십리")), 60.0, 0.0), morning)
        assertEquals((trip.rides.single().wait - MARGIN).coerceAtLeast(0.0), trip.hold, 0.1)
        assertEquals(trip.seconds - trip.hold, trip.door, 0.1)
    }

    @Test fun matchesTheMapsNames() {
        assertEquals("서울", Timetable.plain("서울역"))
        assertEquals("총신대입구", Timetable.plain("총신대입구(이수)"))
        assertEquals("2", Timetable.key("2호선 성수지선"))
        assertNull(Timetable.key("대구 1호선"))
    }
}
