package rw.itunda.jason

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GazeTest {
    @Test fun looksWhenWordsPointAtSomething() {
        listOf("이거 어때?", "나 어때", "지금 뭐가 보여?", "How do I look?", "What is this?", "Do you like my shirt?")
            .forEach { assertTrue(it, wantsEyes(it)) }
    }

    @Test fun ordinaryTalkDoesNotUseTheCamera() {
        listOf("오늘 너무 피곤해", "이번 주 일정 어때?", "What's this week like?", "How about this weekend?", "I see, thanks")
            .forEach { assertFalse(it, wantsEyes(it)) }
    }
}
