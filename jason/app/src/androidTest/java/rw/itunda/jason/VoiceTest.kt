package rw.itunda.jason

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.GeneratedAudio
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The bundled voices load and speak both languages. Also logs how high each voice is. */
@RunWith(AndroidJUnit4::class)
class VoiceTest {
    /** Typical speaking pitch in Hz: the median over voiced 40 ms windows. */
    private fun pitch(audio: GeneratedAudio): Int {
        val rate = audio.sampleRate
        val size = rate / 25
        val found = (0 until audio.samples.size / size).mapNotNull { w ->
            val x = audio.samples.copyOfRange(w * size, (w + 1) * size)
            val energy = x.fold(0.0) { sum, v -> sum + v * v }
            if (energy / size < 0.001) return@mapNotNull null
            fun match(lag: Int) = (0 until size - lag).fold(0.0) { sum, i -> sum + x[i] * x[i + lag] } / energy
            val lags = (rate / 350..rate / 70).map { it to match(it) }
            val best = lags.maxOf { it.second }
            // The shortest strong repeat, so that a multiple of the true period is not picked.
            if (best < 0.4) null else rate / lags.first { it.second >= best * 0.9 }.first
        }.sorted()
        return if (found.isEmpty()) 0 else found[found.size / 2]
    }

    private fun check(audio: GeneratedAudio) {
        assertTrue("too short", audio.samples.size > audio.sampleRate)
        assertTrue("silent", audio.samples.maxOf { abs(it) } > 0.05f)
    }

    @Test fun speaksEnglishAndKorean() {
        val tts = loadVoice(InstrumentationRegistry.getInstrumentation().targetContext)
        Log.i("JasonSmoke", "voices: ${tts.numSpeakers()} at ${tts.sampleRate()} Hz")
        for (voice in 0 until tts.numSpeakers()) {
            val started = System.currentTimeMillis()
            val audio = tts.speakable("Good morning! You have a meeting at three today.", voice)
            val took = System.currentTimeMillis() - started
            check(audio)
            Log.i("JasonSmoke", "voice ${voice + 1}: ${pitch(audio)} Hz, ${audio.samples.size / audio.sampleRate.toFloat()} s in $took ms")
        }
        check(tts.speakable("안녕하세요, 저는 제이슨이에요. 오늘 회의가 있어요.", DEFAULT_VOICE))
        tts.release()
    }
}
