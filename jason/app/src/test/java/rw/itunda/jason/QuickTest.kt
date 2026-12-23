package rw.itunda.jason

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

    @Test fun leavesEverythingElseToTheModel() {
        assertNull(quick("cancel the 5 minute timer"))
        assertNull(quick("add a meeting today at 3"))
        assertNull(quick("wake me with the briefing at 6:30"))
        assertNull(quick("set an alarm for 7 pm on Friday"))
        assertNull(quick("what"))
    }
}
