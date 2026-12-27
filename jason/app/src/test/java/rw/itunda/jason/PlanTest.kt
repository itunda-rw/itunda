package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    private val prefs = Prefs()

    @Test fun knowsWhenToLeave() {
        val start = java.time.LocalDateTime.of(2026, 12, 28, 15, 0)
        val dentist = Event("치과", start, start.plusHours(1))
        val travel: Travel = { 40 }
        fun due(minutesBefore: Long) = dueNudges(start.minusMinutes(minutesBefore), listOf(dentist), prefs, emptySet(), travel)
            .filter { it is Nudge.Before || it is Nudge.Leave }.map { it.javaClass.simpleName }
        assertTrue(due(75).isEmpty())
        assertTrue(due(70) == listOf("Before"))
        assertTrue(due(40) == listOf("Leave"))
        assertTrue(due(10) == listOf("Leave"))
    }
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2027, 1, day, hour, minute)
    private fun event(title: String, start: LocalDateTime, minutes: Long = 60) =
        Event(title, start, start.plusMinutes(minutes))

    private val meeting = event("Meeting", at(5, 15))

    @Test fun remindsOneLeadTimeBeforeAndOnlyOnce() {
        assertTrue(dueNudges(at(5, 13, 59), listOf(meeting), prefs, emptySet()).none { it is Nudge.Before })
        val due = dueNudges(at(5, 14), listOf(meeting), prefs, emptySet()).filterIsInstance<Nudge.Before>()
        assertEquals(1, due.size)
        assertTrue(dueNudges(at(5, 14, 5), listOf(meeting), prefs, setOf(due[0].key)).isEmpty())
    }

    @Test fun eventAddedLateStillGetsAReminderButAStartedOneDoesNot() {
        assertEquals(1, dueNudges(at(5, 14, 50), listOf(meeting), prefs, emptySet()).filterIsInstance<Nudge.Before>().size)
        assertTrue(dueNudges(at(5, 15), listOf(meeting), prefs, emptySet()).none { it is Nudge.Before })
    }

    @Test fun briefingsAreDroppedWhenVeryLate() {
        assertTrue(dueNudges(at(5, 7, 30), emptyList(), prefs, emptySet()).single() is Nudge.Morning)
        assertTrue(dueNudges(at(5, 11), emptyList(), prefs, emptySet()).isEmpty())
        // Last night's wrap-up is still useful just after midnight.
        assertTrue(dueNudges(at(6, 0, 30), emptyList(), prefs, emptySet()).single() is Nudge.Evening)
    }

    @Test fun wakesForTheNextNudgeOrWithinHalfAnHour() {
        assertEquals(at(5, 14), nextWake(at(5, 13, 45), listOf(meeting), prefs))
        assertEquals(at(5, 12, 30), nextWake(at(5, 12), listOf(meeting), prefs))
    }

    @Test fun findsOverlapsButNotBackToBack() {
        val a = event("A", at(5, 10))
        assertEquals(1, conflicts(listOf(a, event("B", at(5, 10, 30)))).size)
        assertTrue(conflicts(listOf(a, event("C", at(5, 11)))).isEmpty())
    }

    @Test fun eveningSaysWhenToGetReadyTomorrow() {
        val text = eveningBrief(at(4, 22).toLocalDate(), listOf(meeting), listOf("Call Eric"), prefs)
        assertTrue(text, "at 2:00 PM" in text && "Call Eric" in text)
    }
}
