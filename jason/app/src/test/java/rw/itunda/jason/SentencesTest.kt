package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Test

class SentencesTest {
    @Test fun splitsAndDropsWhatShouldNotBeReadOut() {
        assertEquals(listOf("Hi!", "You have one thing today.", "3:00 PM: Meeting"), sentences("Hi! 🏢💼 You have one thing today.\n3:00 PM: **Meeting**"))
        assertEquals(emptyList<String>(), sentences("👍 …"))
    }
}
