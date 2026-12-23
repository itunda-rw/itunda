package rw.itunda.jason

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickTest {
    @Test fun timers() {
        assertEquals(Quick.Timer(120), quick("Set a timer for 2 minutes."))
        assertEquals(Quick.Timer(90), quick("start timer for 90 seconds"))
        assertEquals(Quick.Timer(5400), quick("set a timer for 1 hour and 30 minutes"))
        assertEquals(Quick.Timer(300), quick("5 minute timer"))
        assertEquals(Quick.Timer(180), quick("3분 타이머 해줘"))
    }

    @Test fun alarms() {
        assertEquals(Quick.Alarm(6, 30), quick("Wake me up at 6:30"))
        assertEquals(Quick.Alarm(19, 0), quick("set an alarm for 7 pm"))
        assertEquals(Quick.Alarm(0, 5), quick("alarm at 12:05 a.m."))
        assertNull(quick("set an alarm for 7"))
    }

    @Test fun days() {
        assertEquals(Quick.Today, quick("What's on today?"))
        assertEquals(Quick.Tomorrow, quick("tomorrow"))
        assertEquals(Quick.Today, quick("오늘 일정 알려줘"))
    }

    @Test fun eventsAndSettings() {
        assertEquals(Quick.Event("Meeting with Eric", "tomorrow", LocalTime.of(15, 0)), quick("Add a meeting with Eric tomorrow at 3"))
        assertEquals(Quick.Event("Dentist", "friday", LocalTime.of(9, 30)), quick("book dentist at 9:30 am on Friday"))
        assertEquals(Quick.Briefing(true, LocalTime.of(6, 30)), quick("wake me with the briefing at 6:30"))
        assertEquals(Quick.Lead(90), quick("Remind me 90 minutes before meetings"))
        assertEquals(Quick.Remember("I don't like early meetings"), quick("Remember I don't like early meetings."))
        assertEquals(Quick.AddTask("cancel the gym"), quick("remind me to cancel the gym"))
        assertEquals(Quick.Voice(false), quick("Stop talking out loud"))
    }

    @Test fun voice() {
        assertEquals(Quick.ChangeVoice(null), quick("Next voice"))
        assertEquals(Quick.ChangeVoice(3), quick("voice 3"))
        assertEquals(Quick.ChangeVoice(7), quick("목소리 7번"))
        assertEquals(Quick.Pitch(true), quick("더 귀엽게"))
    }

    @Test fun leavesEverythingElseToTheModel() {
        assertNull(quick("cancel the 5 minute timer"))
        assertNull(quick("set an alarm for 7 pm on Friday"))
        assertNull(quick("what"))
    }
}
