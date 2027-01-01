package rw.itunda.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBrowseTest {
    @Test fun putsEachOfTheThirtyDistrictsInOneProvince() {
        val districts = AddressBrowse.PROVINCES.flatMap { it.second }
        assertEquals(30, districts.size)
        assertEquals(30, districts.toSet().size)
    }

    @Test fun picksAPointInsideABentVillage() {
        // A "U": the middle of its box is the gap between the arms.
        val u = listOf(doubleArrayOf(0.0, 0.0, 3.0, 0.0, 3.0, 1.0, 1.0, 1.0, 1.0, 2.0, 3.0, 2.0, 3.0, 3.0, 0.0, 3.0))
        val (lat, lon) = AddressBrowse.within(u)!!
        assertTrue("$lat, $lon", Areas.inside(lat, lon, u))
    }
}
