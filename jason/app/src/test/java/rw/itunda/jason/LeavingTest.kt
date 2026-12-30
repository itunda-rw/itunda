package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeavingTest {
    private val at = LocalDateTime.of(2026, 12, 31, 15, 0)
    private fun event(title: String, place: String? = null) = Event(title, at, at.plusHours(1), place = place)

    @Test fun findsThePlaceInTheLocationOrTheTitle() {
        assertEquals(listOf("서울역", "서울"), placeNames(event("회의", "서울역, 대한민국 서울특별시")).take(2))
        assertTrue("강남역" in placeNames(event("강남역에서 친구 만나기")))
    }

    @Test fun walksWhenItIsShortAndAsksTransitAgainForTheRealTime() {
        val none = { _: LocalDateTime -> null }
        assertEquals(18 to "걸어서", allow(at, Going(600.0, "걸어서"), none) { null })
        val asked = ArrayList<LocalDateTime>()
        val found = allow(at, Going(3 * 3600.0, "걸어서"), { leave -> asked.add(leave); Going(3000.0, "지하철") }) { null }
        assertEquals(58 to "지하철", found)
        assertEquals(listOf(at.minusHours(1), at.minusMinutes(58)), asked)
        assertEquals(38 to "차로", allow(at, null, none) { Going(1800.0, "차로") })
    }
}
