package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScannerTest {
    private val room = IntArray(256) { if (it < 128) 60 else 160 }
    private val held = IntArray(256) { if (it % 16 < 8) 220 else 20 }

    private fun watch(scanner: Scanner, from: Long, to: Long, thumb: IntArray, smile: Float = 0f, face: Boolean? = true) =
        (from until to step 400).mapNotNull { scanner.see(Sight(face, smile, 1f, thumb), it) }

    @Test fun aQuietSceneSaysNothing() {
        assertEquals(emptyList<Notice>(), watch(Scanner(), 0, 60_000, room))
    }

    @Test fun somethingHeldUpIsNoticedOnce() {
        val scanner = Scanner()
        watch(scanner, 0, 8_000, room)
        assertEquals(listOf(Notice.SHOWING), watch(scanner, 8_000, 40_000, held))
    }

    @Test fun aSmileIsNoticedButNotAgainAndAgain() {
        val scanner = Scanner()
        watch(scanner, 0, 8_000, room)
        assertEquals(listOf(Notice.SMILE), watch(scanner, 8_000, 60_000, room, smile = 0.95f))
    }

    @Test fun facesAreIgnoredOnTheBackCamera() {
        assertEquals(emptyList<Notice>(), watch(Scanner(), 0, 60_000, room, face = null))
    }

    @Test fun brighterLightIsNotAChange() {
        assertEquals(0, difference(room, IntArray(256) { room[it] + 40 }))
    }

    @Test fun tagsBecomeATone() {
        assertEquals("laughing", toneOf("<|NEUTRAL|>", "<|Laughter|>"))
        assertEquals("sad", toneOf("<|SAD|>", "<|Speech|>"))
        assertNull(toneOf("<|NEUTRAL|>", "<|Speech|>"))
    }
}
