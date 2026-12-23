package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Test

class SentencesTest {
    @Test fun picksTheLanguagePerSentence() {
        assertEquals("ko", languageOf("안녕하세요, 저는 제이슨이에요."))
        assertEquals("ko", languageOf("3:00 PM: 회의"))
        assertEquals("en", languageOf("Meeting with 민수 at the office."))
        assertEquals("en", languageOf("Hello!"))
    }

    @Test fun splitsAndDropsWhatShouldNotBeReadOut() {
        assertEquals(listOf("Hi!", "You have one thing today.", "3:00 PM: Meeting"), sentences("Hi! 🏢💼 You have one thing today.\n3:00 PM: **Meeting**"))
        assertEquals(emptyList<String>(), sentences("👍 …"))
    }
}
