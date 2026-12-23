package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JournalTest {
    private val now = LocalDateTime.of(2026, 12, 24, 2, 0)
    private fun due(text: String) = followUpIn(text, now)?.let { "${it.topic} ${it.due}" }

    @Test fun noticesWhatToAskAbout() {
        assertEquals("발표 2026-12-25T11:00", due("내일 오전 10시에 중요한 발표가 있는데 어떻게 준비하면 좋을까?"))
        assertEquals("exam 2026-12-25T18:00", due("I have an exam tomorrow and I'm nervous."))
        assertEquals("면접 2026-12-24T18:00", due("오늘 면접이라 떨려"))
    }

    @Test fun ignoresQuestionsAboutTheSchedule() {
        assertNull(due("오늘 회의 몇 시에 있어?"))
        assertNull(due("What meetings do I have today?"))
        assertNull(due("내일 발표 취소됐어"))
        assertNull(due("I love the latest trip photos"))
    }
}
