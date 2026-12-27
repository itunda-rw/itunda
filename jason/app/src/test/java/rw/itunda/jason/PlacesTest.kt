package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlacesTest {
    @Test fun travelAndThingsToBring() {
        assertEquals(Quick.Places(PlaceAsk.Travel("치과", 40)), quick("치과까지 40분 걸려"))
        assertEquals(Quick.Places(PlaceAsk.Travel("회사", 70)), quick("회사까지는 1시간 10분 정도 걸려요"))
        assertEquals(Quick.Places(PlaceAsk.Travel("dentist", 40)), quick("It takes 40 minutes to get to the dentist"))
        assertEquals(Quick.Places(PlaceAsk.Bring("치과", "보험증")), quick("치과 갈 때 보험증 챙겨"))
        assertEquals(Quick.Places(PlaceAsk.Bring("헬스장", "운동화")), quick("내일 헬스장 갈 때 운동화를 챙겨야 해"))
        assertEquals(Quick.Places(PlaceAsk.Bring("dentist", "card")), quick("remind me to bring my card to the dentist"))
        assertEquals(Quick.Places(PlaceAsk.Items("치과")), quick("치과 준비물 뭐야?"))
        assertEquals(Quick.Places(PlaceAsk.Clear("치과")), quick("치과 준비물 지워 줘"))
        assertEquals(Quick.Ready(20), quick("준비하는 데 20분 걸려"))
    }

    @Test fun talkStaysTalk() {
        assertNull(quick("밥은 잘 챙겨 먹었어?"))
        assertNull(quick("나 좀 챙겨"))
    }

    @Test fun answersAndMatching() {
        assertEquals(40, minutesIn("40분"))
        assertEquals(60, minutesIn("about 1 hour"))
        assertNull(minutesIn("몰라"))
        val places = listOf(Place("치과", 40), Place("강남 치과", 60))
        assertEquals(60, placeFor(places, "강남치과 검진")?.travel)
        assertEquals(40, placeFor(places, "치과")?.travel)
        assertNull(placeFor(places, "회의"))
    }
}
