package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Test

class PinTest {
    private val cafe = Spot("카페 봄", "", "cafe", 37.4341, 127.1301)
    private val station = Spot("모란", "", "station", 37.4355, 127.1300)

    @Test fun namesAPressedSpotAfterWhatIsBesideIt() {
        assertEquals("모란역 근처", pinSpot(listOf(cafe, station), 37.4340, 127.1300).name)
        assertEquals("카페 봄 근처", pinSpot(listOf(cafe), 37.4340, 127.1300).name)
        assertEquals("선택한 위치", pinSpot(listOf(cafe), 37.4400, 127.1300).name)
    }
}
