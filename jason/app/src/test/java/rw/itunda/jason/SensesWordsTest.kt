package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensesWordsTest {
    @Test fun ignoresNoise() {
        assertFalse(worthAnswering("Um."))
        assertFalse(worthAnswering("。"))
        assertTrue(worthAnswering("네."))
        assertTrue(worthAnswering("Yes."))
    }

    @Test fun says() {
        assertEquals("I think I see: cup, desk.", describe(Seen(listOf("cup", "desk"), ""), reading = false))
        assertEquals("It says: EXIT here", describe(Seen(listOf("sign"), "EXIT\nhere"), reading = true))
    }

    @Test fun eyesAndEarsCommands() {
        assertEquals(Quick.Look(reading = false, front = false), quick("What do you see?"))
        assertEquals(Quick.Look(reading = true, front = false), quick("이거 읽어줘"))
        assertEquals(Quick.Look(reading = false, front = true), quick("Look at me."))
        assertEquals(Quick.Listen(false), quick("Stop listening."))
    }
}
