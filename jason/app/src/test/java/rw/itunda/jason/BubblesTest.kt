package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BubblesTest {
    @Test fun sendsOneThoughtAtATime() {
        assertEquals(listOf("헉, 진짜?", "고생했어요.", "오늘은 일찍 자요~"), bubbles("헉, 진짜? 고생했어요. 오늘은 일찍 자요~"))
        assertEquals(listOf("Nice one!"), bubbles("Nice one!"))
    }

    @Test fun keepsAListTogether() {
        assertEquals(listOf("Today:\n3:00 PM: Meeting\n7:00 PM: Dinner", "Good luck."), bubbles("Today:\n3:00 PM: Meeting\n7:00 PM: Dinner\nGood luck."))
    }

    @Test fun neverFloods() {
        assertEquals(5, bubbles("A. B. C. D. E. F. G.").size)
        assertEquals("E. F. G.", bubbles("A. B. C. D. E. F. G.").last())
    }

    @Test fun quotesTheQuestionWhenThereWasMoreThanOneThing() {
        assertEquals("저녁 뭐 먹을까?", pointOf(listOf("오늘 진짜 바빴어", "저녁 뭐 먹을까?", "ㅠㅠ")))
        assertEquals("Should I go?", pointOf(listOf("It's raining. Should I go? I'm tired.")))
        assertNull(pointOf(listOf("저녁 뭐 먹을까?")))
        assertNull(pointOf(listOf("오늘 바빴어", "피곤해")))
    }

    @Test fun startsTalkingAtTheFirstPause() {
        assertEquals(4, speakableEnd("아이고, 속상", 0))
        assertEquals(0, speakableEnd("아이고 속상", 0))
        assertEquals(4, speakableEnd("Yes. And, then", 0))
        assertEquals(4, speakableEnd("Yes. And, then", 4))
    }
}
