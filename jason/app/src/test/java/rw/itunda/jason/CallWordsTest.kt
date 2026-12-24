package rw.itunda.jason

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallWordsTest {
    @Test fun understandsAskingForACall() {
        assertEquals(Quick.CallMe(seconds = 3, at = null), quick("Call me."))
        assertEquals(Quick.CallMe(seconds = 600, at = null), quick("call me in 10 minutes"))
        assertEquals(Quick.CallMe(seconds = null, at = LocalTime.of(7, 0)), quick("wake me with a call at 7am"))
        assertEquals(Quick.CallMe(seconds = 600, at = null), quick("10분 뒤에 전화해 줘"))
        assertEquals(Quick.CallMe(seconds = null, at = LocalTime.of(20, 0)), quick("저녁 8시에 전화해"))
        assertEquals(Quick.CallBefore(true), quick("call me before meetings"))
        assertNull(quick("call me Eric"))
        assertNull(quick("엄마한테 전화해야 해"))
    }
}
