package rw.itunda.jason

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverheardTest {
    // A Wednesday evening.
    private val now = LocalDateTime.of(2026, 12, 23, 20, 0)
    private fun plan(text: String) = planIn(text, now)?.let { "${it.title} ${it.start}" }

    @Test fun hearsPlans() {
        assertEquals("Meet up 2026-12-24T15:00", plan("Okay, let's meet tomorrow at 3."))
        assertEquals("Lunch 2026-12-25T12:30", plan("Lunch on Friday at 12:30?"))
        assertEquals("약속 2026-12-24T15:00", plan("그럼 내일 3시에 보자"))
        assertEquals("저녁 약속 2026-12-25T19:30", plan("모레 저녁 7시 반에 저녁 먹자"))
        assertEquals("회의 2026-12-24T10:00", plan("내일 오전 열 시에 회의 있어요"))
        assertEquals("Meeting 2026-12-30T15:00", plan("The meeting is Wednesday at three."))
    }

    @Test fun staysQuietOtherwise() {
        assertNull(plan("I watched a film at 3 yesterday"))
        assertNull(plan("We can't meet tomorrow at 3"))
        assertNull(plan("See you tomorrow"))
        assertNull(plan("내일 3시간 정도 걸려"))
        assertNull(plan("오늘 3시에 보자")) // already past
        assertNull(plan("The train leaves tomorrow at 3"))
    }

    @Test fun learnsAboutThePerson() {
        assertEquals("I don't like early meetings", factIn("I don't like early meetings."))
        assertEquals("내 생일은 5월 3일이야", factIn("내 생일은 5월 3일이야"))
        assertEquals("나는 커피 좋아해", factIn("나는 커피 좋아해."))
        assertNull(factIn("I like it"))
        assertNull(factIn("Do I like coffee?"))
        assertNull(factIn("What time is it"))
    }

    @Test fun knowsWhenItIsSpokenTo() {
        val attention = Attention()
        assertEquals(Attention.Verdict.StayQuiet, attention.judge("so how was your day", false, 0, now))
        assertEquals(Attention.Verdict.Answer("what's on today?"), attention.judge("Hey Jason, what's on today?", false, 1_000, now))
        assertEquals(Attention.Verdict.Answer("and tomorrow"), attention.judge("and tomorrow", false, 20_000, now))
        assertEquals(Attention.Verdict.StayQuiet, attention.judge("nice weather", false, 90_000, now))
        assert(attention.judge("let's meet tomorrow at 3", false, 100_000, now) is Attention.Verdict.StepIn)
        assertEquals(Attention.Verdict.StayQuiet, attention.judge("lunch tomorrow at 1", false, 150_000, now))
    }
}
