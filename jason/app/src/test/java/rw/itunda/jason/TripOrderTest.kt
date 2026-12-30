package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Test

class TripOrderTest {
    private val ride = Ride("350", "", emptyList(), 600.0, wait = 0.0, change = 0.0, bus = true)

    @Test fun putsTheWaysInTheOrderAskedFor() {
        val quick = Trip(1000.0, listOf(ride, ride), 300.0, 300.0)
        val direct = Trip(1500.0, listOf(ride), 400.0, 400.0)
        val near = Trip(2000.0, listOf(ride, ride), 50.0, 50.0)
        val all = listOf(direct, near, quick)
        assertEquals(listOf(quick, direct, near), TripOrder.Best.sorted(all))
        assertEquals(direct, TripOrder.FewChanges.sorted(all).first())
        assertEquals(near, TripOrder.LittleWalking.sorted(all).first())
    }
}
