package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeelingTest {
    private fun emoji(text: String) = feelingOf(text)?.emoji

    @Test fun reactsToWhatIsSaid() {
        assertEquals("💤", emoji("어젯밤에 3시간밖에 못 잤어"))
        assertEquals("🤒", emoji("머리도 아픈데"))
        assertEquals("🎉", emoji("I finally finished that report!"))
        assertEquals("👋", emoji("안녕!"))
        assertEquals("💪", emoji("내일 발표가 있어"))
        assertNull(emoji("What time is it?"))
        assertNull(emoji("잠깐만"))
    }
}
