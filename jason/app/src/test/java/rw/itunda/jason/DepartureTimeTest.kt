package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DepartureTimeTest {
    private val now = LocalDateTime.of(2026, 12, 31, 16, 30, 45)

    @Test fun anEarlierClockTimeIsTomorrow() {
        assertEquals(LocalDateTime.of(2026, 12, 31, 18, 0), nextTime(18, 0, now))
        assertEquals(LocalDateTime.of(2027, 1, 1, 7, 30), nextTime(7, 30, now))
        assertEquals(LocalDateTime.of(2026, 12, 31, 16, 30), nextTime(16, 30, now))
    }

    @Test fun saysWhichDay() {
        assertEquals("지금 출발", departureWords(null, now))
        assertEquals("내일 07:30 출발", departureWords(nextTime(7, 30, now), now))
    }

    @Test fun findsTheLatestTimeToSetOutForAnArrival() {
        val now = LocalDateTime.of(2026, 12, 31, 9, 0)
        val by = now.withHour(15)
        assertEquals("내일 07:30 도착", departureWords(nextTime(7, 30, now), now, arriving = true))
        // A steady half hour.
        assertEquals(by.minusMinutes(30), latestStart(by, now) { 1800.0 })
        // A train every 20 minutes taking 30: the last one that fits leaves at 14:20.
        val trains = latestStart(by, now) { at -> val wait = (20 - at.minute % 20) % 20; (wait + 30) * 60.0 }!!
        assertEquals(by.withHour(14), trains.withMinute(0))
        assertEquals(true, trains.plusMinutes(((20 - trains.minute % 20) % 20 + 30).toLong()) <= by)
        assertEquals(null, latestStart(now.plusMinutes(10), now) { 1800.0 })
    }
}
