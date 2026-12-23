package rw.itunda.jason

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The bundled voice really loads and makes sound. */
@RunWith(AndroidJUnit4::class)
class VoiceTest {
    @Test fun speaksASentence() {
        val tts = loadVoice(InstrumentationRegistry.getInstrumentation().targetContext)
        val started = System.currentTimeMillis()
        val audio = tts.generate("Good morning. You have a meeting with Eric at three in the afternoon.")
        val seconds = audio.samples.size / audio.sampleRate.toFloat()
        Log.i("JasonSmoke", "voice: $seconds s of speech in ${System.currentTimeMillis() - started} ms")
        assertTrue("too short: $seconds", seconds > 2f)
        assertTrue("silent", audio.samples.maxOf { kotlin.math.abs(it) } > 0.1f)
        tts.release()
    }
}
