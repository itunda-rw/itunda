package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GesturesTest {
    private fun watch(pitch: List<Float>, yaw: List<Float>): Boolean? {
        val gestures = Gestures()
        return pitch.indices.mapNotNull { gestures.see(pitch[it], yaw[it], it * 200L) }.firstOrNull()
    }
    private val still = List(6) { 0f }

    @Test fun aNodIsYes() = assertEquals(true, watch(listOf(0f, -12f, 0f, -12f, 0f, 0f), still))

    @Test fun aShakeIsNo() = assertEquals(false, watch(still, listOf(0f, 18f, -15f, 16f, 0f, 0f)))

    @Test fun lookingAwayIsNeither() = assertNull(watch(still, listOf(0f, 10f, 25f, 30f, 30f, 30f)))

    @Test fun jitterIsNeither() = assertNull(watch(listOf(0f, 2f, -2f, 3f, -1f, 1f), listOf(1f, -2f, 2f, -1f, 0f, 1f)))

    @Test fun aWhisperStandsOutOnlyOnceHeKnowsYourVoice() {
        val loudness = Loudness()
        fun at(level: Float) = loudness.of(FloatArray(100) { level })
        assertNull(at(0.01f))
        repeat(4) { at(0.2f) }
        assertEquals("speaking much more quietly than usual", at(0.02f))
    }
}
