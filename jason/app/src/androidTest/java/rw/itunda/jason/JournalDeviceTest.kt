package rw.itunda.jason

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JournalDeviceTest {
    @Test fun remembersTheTalkAndAsksOnce() {
        val journal = Journal(InstrumentationRegistry.getInstrumentation().targetContext)
        journal.clear()
        val now = LocalDateTime.of(2026, 12, 24, 2, 0)
        journal.record("내일 발표가 있어", "떨리겠다!", now)
        journal.notice("내일 발표가 있어", now)
        assertTrue("내일 발표가 있어" in journal.recent(now.plusDays(1)))
        assertNull(journal.takeDue(now))
        assertEquals("저번에 말한 발표, 어땠어요?", journal.takeDue(now.plusDays(2)))
        assertNull(journal.takeDue(now.plusDays(2)))
        journal.clear()
    }
}
