package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideGuideTest {
    private val stops = (0..4).map { Stop("$it", 37.0 + it * 0.01, 127.0) }
    private fun trip(bus: Boolean) = Trip(600.0, listOf(Ride("7", "", stops, seconds = 400.0, wait = 60.0, bus = bus)), 0.0, 100.0)
    private fun RideGuide.on(i: Int, now: Long = 0) = at(stops[i].lat, stops[i].lon, now)

    @Test fun countsStopsDownAndSaysWhenToGetOff() {
        val guide = RideGuide(trip(true), 0)
        assertEquals("0에서 7번 타", guide.on(0).title)
        assertEquals("3정거장 남았어", guide.on(1).title)
        assertTrue(!guide.on(1).buzz)
        val next = guide.on(3)
        assertEquals("다음에 내려!", next.title)
        assertTrue(next.buzz && next.say != null)
        assertTrue(!guide.on(3).buzz) // once is enough
        assertTrue(guide.on(4).done)
    }

    @Test fun passingALaterStopOnFootDoesNotStartTheRide() {
        val guide = RideGuide(trip(true), 0)
        assertEquals("0에서 7번 타", guide.on(2).title)
        assertEquals("1정거장", guide.on(3).title.replace("다음에 내려!", "1정거장")) // seen moving on: they are aboard
    }

    @Test fun countsATrainsStopsByTheClockUnderground() {
        val guide = RideGuide(trip(false), 0)
        guide.on(0)
        assertEquals("0역에서 7 타", guide.tick(30_000).title)
        val later = guide.tick(360_000) // 300 of the 400 seconds after boarding
        assertEquals("다음에 내려!", later.title)
        assertTrue("시간표로 어림" in later.detail)
    }
}
