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

    @Test fun resolvesNearbyAndLongerNamesWithoutGuessing() {
        val station = Spot("모란역", "", "station", 37.4340, 127.1300)
        val cafe = Spot("카페 봄", "", "cafe", 37.4345, 127.1305)
        val twin = Spot("카페 봄", "", "cafe", 37.60, 127.00)
        val branch = Spot("빵집 모란역점", "", "cafe", 37.4350, 127.1310)
        val map = listOf(station, cafe, twin, branch)
        val find = { q: String -> map.filter { q.replace(" ", "") in it.name.replace(" ", "") } }
        fun at(title: String, place: String? = null) = resolvePlace(event(title, place), { null }, find)
        assertEquals(station, at("약속", "모란역 근처"))
        assertEquals(cafe, at("약속", "모란역 앞 카페 봄"))
        assertEquals(station, at("약속", "모란역 근처 없는가게"))
        assertEquals(branch, at("약속", "모란역점"))
        assertEquals(null, at("약속", "카페"))
    }

    @Test fun takesTheLastTrainThatStillArrivesInTime() {
        val trains = (6..20).map { hour ->
            val leaves = at.withHour(hour).withMinute(0)
            Journey(emptyList(), leaves, leaves.plusHours(3))
        }
        val found = lastBy(at.withHour(14), at.withHour(5)) { from -> trains.filter { it.leave > from }.take(3) }
        assertEquals(11, found?.leave?.hour)
        assertEquals(null, lastBy(at.withHour(8), at.withHour(5)) { from -> trains.filter { it.leave > from }.take(3) })
    }
}
