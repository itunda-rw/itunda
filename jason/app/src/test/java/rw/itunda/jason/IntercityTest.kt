package rw.itunda.jason

import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against the real packed file, on an ordinary Wednesday. */
class IntercityTest {
    private val rail = File("src/main/assets/intercity.bin").inputStream().use { Intercity(it) }
    private val morning = LocalDateTime.of(2026, 12, 30, 8, 0)

    @Test fun goesFromSeoulToBusanByKtx() {
        val found = rail.journeys(mapOf("서울" to 10), mapOf("부산" to 5), morning)
        assertEquals(3, found.size)
        val first = found.first()
        assertTrue(first.legs.single().kind.startsWith("KTX"))
        assertTrue(first.seconds in 2.5 * 3600..4.0 * 3600)
        assertEquals(first.legs.first().leaves.minusMinutes(13), first.leave)
        assertTrue(found[1].leave > first.leave)
    }

    @Test fun legsFollowOneAnother() {
        val trip = rail.journeys(mapOf("광주송정" to 5), mapOf("강릉" to 5), morning, 1).single()
        assertTrue(trip.legs.size >= 2)
        trip.legs.zipWithNext().forEach { (a, b) ->
            assertEquals(a.to, b.from)
            assertTrue(b.leaves >= a.arrives.plusMinutes(10))
        }
    }

    @Test fun lateAtNightItOffersTomorrow() {
        val trip = rail.journeys(mapOf("서울" to 10), mapOf("부산" to 5), morning.withHour(23).withMinute(50), 1).single()
        assertEquals(morning.toLocalDate().plusDays(1), trip.legs.first().leaves.toLocalDate())
    }

    @Test fun tellsSameNamesApartByTheirNeighbours() {
        val placed = Intercity.place(
            mapOf("가" to listOf(37.0 to 127.0, 35.0 to 129.0), "나" to listOf(35.1 to 129.1)),
            mapOf("가" to setOf("나"), "나" to setOf("가")),
        )
        assertEquals(35.0 to 129.0, placed["가"])
    }
}
