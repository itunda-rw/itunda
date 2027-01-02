package rw.itunda.maps

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** numbers.bin was written by maps/house_numbers.py, so this also checks that the two agree. */
class NumbersTest {
    private val numbers = Numbers(ByteBuffer.wrap(javaClass.getResourceAsStream("/numbers.bin")!!.readBytes()))

    @Test fun readsTheNumberOfTheBuildingAtASpot() {
        val house = numbers.at(-1.9501, 30.0715)!!
        assertEquals("2 KG 1 Avenue", house.label())
        assertNull(numbers.at(-1.9480, 30.0650))
    }

    @Test fun findsAStreetNumberHoweverItIsTyped() {
        for (typed in listOf("13 KG 1 Avenue", "13 kg 1 ave", "KG 1 Ave 13", "13 KG 1")) {
            assertEquals(typed, -1.9499, numbers.find(typed).single().lat, 0.0001)
        }
        assertTrue(numbers.find("KG 1").isEmpty())
        assertTrue(numbers.find("3 KG 1 Avenue").isEmpty())
    }

    @Test fun tellsApartTheBuildingsOfOneSection() {
        val second = numbers.find("13-1 KG 1 Avenue").single()
        assertEquals("13-1 KG 1 Avenue", second.label())
        assertEquals(-1.9496, second.lat, 0.0001)
        assertEquals(-1.9496, numbers.find("KG 1 Ave 13-1").single().lat, 0.0001)
    }

    @Test fun takesOnlyAHouseNumberBeforeAStreetForAnAddress() {
        for (real in listOf("13 KN 27 Street, Ishema", "8 KG 7St, Kacyiru", "7, Boulevard de l'Umuganda", "12A Umuganda Road")) {
            assertTrue(real, Address.numbered(real))
        }
        for (other in listOf("5th Floor/, Blue Star House, Kacyiru", "2nd floor, KN 4 Ave", "1000 Kigali", "KG 7 Avenue")) {
            assertTrue(other, !Address.numbered(other))
        }
    }

    @Test fun goesToTheFrontBuildingOfAPlot() {
        // The building behind is found by a tap, and says the same number; a search goes to the front one.
        assertEquals("2 KG 1 Avenue", numbers.at(-1.9503, 30.0715, 5.0)!!.label())
        assertEquals(-1.9501, numbers.find("2 KG 1 Avenue").single().lat, 0.0001)
    }

    @Test fun listsTheNumbersToWriteInABoxOncePerPlot() {
        val shown = numbers.within(-1.9510, 30.0700, -1.9490, 30.0730).map { it.text }
        assertTrue("$shown", "13-1" in shown)
        assertEquals("$shown", 1, shown.count { it == "2" })
        assertTrue(numbers.within(-1.9480, 30.0640, -1.9470, 30.0650).isEmpty())
    }

    @Test fun findsANumberInAVillage() {
        val house = numbers.find("12 Amahoro").single()
        assertEquals("No. 12, Amahoro village, Remera", house.label())
        assertEquals(1, numbers.find("Amahoro village Remera 12").size)
    }
}
