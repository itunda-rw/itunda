package rw.itunda.jason

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapTest {
    @Test fun understandsAskingForAPlace() {
        assertEquals("강남역", mapAsk("강남역 어디야?"))
        assertEquals("서울숲", mapAsk("서울숲 지도에서 보여줘"))
        assertEquals("Seoul Station", mapAsk("Where is Seoul Station?"))
        assertEquals("", mapAsk("지도 보여줘"))
        assertNull(mapAsk("너 어디야?"))
        assertNull(mapAsk("오늘 뭐 했어"))
    }

    @Test fun ranksTheStationAndTheExactNameFirst() {
        val places = listOf(
            Spot("강남역 국밥", "", "restaurant", 37.49, 127.02),
            Spot("강남", "Gangnam", "station", 37.4979, 127.0276),
            Spot("강남구청", "", "townhall", 37.51, 127.04),
        )
        assertEquals("강남", PlaceSearch.search(places, "강남").first().name)
        assertEquals("강남", PlaceSearch.search(places, "gangnam").first().name)
    }

    @Test fun aRoughPositionIsOnlyHeardWhenNothingSharperIsAbout() {
        assertTrue(worthHearing(10f, 60_000))
        assertTrue(!worthHearing(200f, 3_000))
        assertTrue(worthHearing(200f, 30_000))
    }
}
