package rw.itunda.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressTextTest {
    private fun mains(query: String) = AddressText.readings(query).map { it.main }

    @Test fun readsTheMapsOwnVillageAddress() {
        val read = AddressText.readings("No. 438, Nyiraruhengeri village, Cyuve").single()
        assertEquals("438 Nyiraruhengeri village", read.main)
        assertEquals(listOf("Cyuve"), read.within)
        assertEquals("438 X", mains("Nimero 438, Umudugudu wa X, Cyuve").single())
    }

    @Test fun leavesOutWhatTheCardSaysAboutTheNumber() {
        assertEquals("136 KG 7 Avenue", mains("136 KG 7 Avenue · itunda estimate, may differ").first())
    }

    @Test fun triesTheLastWordsAsTheSector() {
        val read = AddressText.readings("136 KG 7 Avenue Kacyiru")
        assertTrue(read.any { it.main == "136 KG 7 Avenue" && it.within == listOf("Kacyiru") && it.must })
    }

    @Test fun checksTheAreaByWholeWords() {
        val address = "KG 7 Avenue, Kamuhire village, Kamatamu cell, Kacyiru sector, Gasabo district"
        assertTrue(AddressText.isWithin(address, listOf("Kacyiru", "Gasabo district", "Rwanda")))
        assertTrue(!AddressText.isWithin(address, listOf("Kacyi")))
        assertTrue(!AddressText.isWithin(address, listOf("Remera")))
    }

    @Test fun searchReadsBackWhatIsCopied() {
        val area = "Amahoro village, Kagina cell, Remera sector, Gasabo district"
        val numbered = AddressText.readings(copied("136 KG 7 Avenue", "KG 7 Avenue", area)).single()
        assertEquals("136 KG 7 Avenue", numbered.main)
        val village = AddressText.readings(copied("No. 12, Amahoro village, Remera", "KG 7 Avenue", area)).single()
        assertEquals("12 Amahoro village", village.main)
        assertEquals("KG 7 Avenue, $area", copied(null, "KG 7 Avenue", area))
    }
}
