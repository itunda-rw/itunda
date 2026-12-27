package rw.itunda.jason

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnsTest {
    @Test fun waitsForTheRestOfASentence() {
        assertTrue(unfinished("오늘 회사에 갔는데."))
        assertTrue(unfinished("I wanted to call her but"))
        assertFalse(unfinished("오늘 너무 피곤해."))
        assertFalse(unfinished("Should I go?"))
        assertFalse(unfinished("I'm tired."))
    }

    @Test fun knowsHisOwnVoice() {
        assertTrue(isEcho("따뜻한 국밥 어때요", "아이고, 고생했어요. 따뜻한 국밥 어때요?"))
        assertFalse(isEcho("아니 나 국수 먹고 싶어", "아이고, 고생했어요. 따뜻한 국밥 어때요?"))
        assertFalse(isEcho("잠깐만", ""))
    }

    @Test fun tellsANodFromAnInterruption() {
        assertTrue(isNod("응."))
        assertTrue(isNod("Uh-huh"))
        assertTrue(isStop("잠깐만!"))
        assertTrue(isStop("Hold on."))
        assertFalse(isNod("근데 나 할 말 있어"))
        assertFalse(isStop("그만둘까 고민이야"))
    }
}
