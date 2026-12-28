package rw.itunda.jason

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
            "강남역 국밥\t\trestaurant\t37.49\t127.02",
            "강남\tGangnam\tstation\t37.4979\t127.0276",
            "강남구청\t\ttownhall\t37.51\t127.04",
        ).mapNotNull(PlaceSearch::parse)
        assertEquals("강남", PlaceSearch.search(places, "강남").first().name)
        assertEquals("강남", PlaceSearch.search(places, "gangnam").first().name)
    }
}
