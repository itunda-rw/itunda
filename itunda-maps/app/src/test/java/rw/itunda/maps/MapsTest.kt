package rw.itunda.maps

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapsTest {
    private val router = Router(ByteBuffer.wrap(javaClass.getResourceAsStream("/grid.bin")!!.readBytes()))

    @Test fun findsAWayAcrossTheBlocksByMotoCarAndFoot() {
        val moto = router.route(-1.95, 30.06, -1.948, 30.062, By.Moto)!!
        val car = router.route(-1.95, 30.06, -1.948, 30.062, By.Drive)!!
        val walk = router.route(-1.95, 30.06, -1.948, 30.062, By.Walk)!!
        assertEquals(445.0, moto.meters, 10.0)
        assertTrue(moto.seconds < car.seconds && car.seconds < walk.seconds)
        // One block up and one across: a turn at a junction of three roads.
        assertNotNull(router.route(-1.95, 30.06, -1.949, 30.061, By.Moto)!!.turns.firstOrNull())
    }

    @Test fun givesNoWayFromFarOffTheMap() = assertNull(router.route(-2.5, 29.0, -1.948, 30.062, By.Moto))

    @Test fun searchPutsTownsAndExactNamesFirst() {
        val list = listOf(
            Spot("Kimironko Pharmacy", "", "pharmacy", -1.9, 30.1),
            Spot("Kimironko Market", "Isoko rya Kimironko", "marketplace", -1.95, 30.126),
            Spot("Kimironko", "", "suburb", -1.95, 30.12),
        )
        assertEquals("Kimironko", PlaceSearch.search(list, "kimironko").first().name)
        assertEquals("Kimironko Market", PlaceSearch.search(list, "isoko").first().name)
    }

    @Test fun saysTurnsInBothLanguages() {
        val turn = Turn(Turning.Left, 10.0, "KN 3 Rd")
        assertEquals("turn left onto KN 3 Rd", turnWords(turn, false))
        assertEquals("kata ibumoso, KN 3 Rd", turnWords(turn, true))
        assertEquals("1 h 5 min", duration(3900.0))
        assertEquals("1.5 km", distance(1500.0))
        assertTrue(onTheMap(-1.94, 30.06))
    }
}
