package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CheckInsTest {
    private val now = LocalDateTime.of(2026, 12, 28, 16, 0)
    private fun event(title: String, endedMinutesAgo: Long, repeats: Boolean = false) =
        Event(title, now.minusMinutes(endedMinutesAgo + 60), now.minusMinutes(endedMinutesAgo), repeats = repeats)

    @Test fun asksOnceAboutWhatJustFinished() {
        val events = listOf(event("치과", 20))
        val (event, key) = checkInDue(now, events, emptySet())!!
        assertEquals("치과 어땠어?", checkInText(event.title, korean = true))
        assertNull(checkInDue(now, events, setOf(key)))
    }

    @Test fun leavesAloneWhatIsNotNews() {
        assertNull(checkInDue(now, listOf(event("standup", 20, repeats = true)), emptySet()))
        assertNull(checkInDue(now, listOf(event("lunch", 5)), emptySet()))
        assertNull(checkInDue(now, listOf(event("lunch", 240)), emptySet()))
        assertNull(checkInDue(now.withHour(23), listOf(event("lunch", 20)), emptySet()))
    }

    @Test fun asksAtMostTwiceADay() {
        val asked = setOf("2026-12-28 a after", "2026-12-28 b after")
        assertNull(checkInDue(now, listOf(event("치과", 20)), asked))
    }
}
