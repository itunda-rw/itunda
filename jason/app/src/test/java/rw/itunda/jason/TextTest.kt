package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextTest {
    @Test fun parsesModelTimes() {
        assertEquals(LocalDateTime.of(2027, 1, 5, 14, 30), parseStamp("2027-01-05 14:30"))
        assertEquals(LocalDateTime.of(2027, 1, 5, 14, 30), parseStamp("2027-01-05T14:30:00"))
    }

    @Test fun rejectsImpossibleTimes() {
        assertNull(parseStamp("2027-02-30 10:00"))
        assertNull(parseStamp("tomorrow 3pm"))
    }

    @Test fun hidesThinking() {
        assertEquals("Hi", visibleText("<think>hmm</think>\n\nHi"))
        assertEquals("", visibleText("<think>still going"))
    }
}
