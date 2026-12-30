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
}
