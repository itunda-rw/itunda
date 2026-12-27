package rw.itunda.iris.tools

import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarAgendaReaderTest {
    @Test
    fun emptyAgendaExplainsThatThereAreNoEvents() {
        val result = CalendarAgenda("Wednesday, December 23, 2026", emptyList()).asPlainLanguage()
        assertTrue(result.contains("Your schedule for Wednesday, December 23, 2026."))
        assertTrue(result.contains("You have no calendar events today."))
    }

    @Test
    fun agendaListsEventsInSuppliedOrderWithLocation() {
        val first = CalendarAgendaEvent(
            title = "Doctor",
            beginMillis = 0L,
            endMillis = 3_600_000L,
            location = "Clinic",
            allDay = false,
        )
        val second = CalendarAgendaEvent(
            title = "Birthday",
            beginMillis = 0L,
            endMillis = 86_400_000L,
            location = null,
            allDay = true,
        )
        val result = CalendarAgenda("Today", listOf(first, second)).asPlainLanguage()
        assertTrue(result.contains("You have 2 events today."))
        assertTrue(result.indexOf("Doctor") < result.indexOf("Birthday"))
        assertTrue(result.contains("(Clinic)"))
        assertTrue(result.contains("All day"))
    }
}
