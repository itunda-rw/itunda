package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripPlanTest {
    // Stations 0.01 of latitude apart, about 1.11 km.
    private fun ride(line: String, from: Int, to: Int) =
        Ride(line, "#000000", (from..to).map { Stop("$it", 37.0 + it * 0.01, 127.0) }, (to - from) * 120.0)

    private fun trip(vararg rides: Ride) = Trip(0.0, rides.toList(), walkTo = 0.0, walkFrom = 0.0)

    @Test fun timesEachTrain() {
        val times = timed(trip(ride("2호선", 0, 2), ride("4호선", 2, 3)))
        assertEquals(WAIT, times[0].boards, 0.1)
        assertEquals(WAIT + 240, times[0].leaves, 0.1)
        assertEquals(times[0].leaves + CHANGE + WAIT, times[1].boards, 0.1)
    }

    @Test fun chargesByDistance() {
        assertEquals(1_550, fare(trip(ride("2호선", 0, 8)))) // 8.9 km
        assertEquals(1_950, fare(trip(ride("수인·분당선", 0, 23)))) // 25.6 km
    }

    @Test fun doesNotGuessAFareItDoesNotKnow() {
        assertNull(fare(trip(ride("신분당선", 0, 8))))
        assertNull(fare(trip(ride("부산 1호선", 0, 8))))
    }
}
