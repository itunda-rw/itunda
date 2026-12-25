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

    @Test fun dropsPromisesHeCannotKeep() {
        assertEquals("아, 미안해. 어떤 장르 좋아해?", honest("아, 미안해. 지금 바로 내가 찾아서 보내줄게. 어떤 장르 좋아해?"))
        assertEquals("그거 완전 재밌지!", honest("그거 완전 재밌지! 바로 찾아볼게."))
        assertEquals("Sure.", honest("Sure. I'll send you the list tonight."))
        assertEquals("라이어 게임 어때?", honest("라이어 게임 어때?"))
        assertEquals("I'll remind you 10 minutes before.", honest("I'll remind you 10 minutes before."))
    }
}
