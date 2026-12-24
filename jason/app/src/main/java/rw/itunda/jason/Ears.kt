package rw.itunda.jason

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import kotlin.concurrent.thread

private const val RATE = 16_000
private val FILLERS = setOf("uh", "um", "hmm", "mm", "ah", "oh", "음", "어", "아", "그")

/** Noise and hesitation that should not get an answer. */
fun worthAnswering(text: String): Boolean {
    val words = text.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim()
    return words !in FILLERS && (words.length > 1 || words == "네" || words == "응")
}

/**
 * Jason's ears: Silero finds where speech starts and ends, SenseVoice writes it down.
 * Audio is processed on the phone and never saved.
 */
class Ears(context: Context, model: File, tokens: File) {
    private val recognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(model = model.path),
                tokens = tokens.path,
                numThreads = 2,
            ),
        ),
    )
    private val vad = Vad(
        assetManager = context.assets,
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = "ears/silero_vad.onnx",
                // Long enough that a pause for breath does not cut a sentence in two.
                minSilenceDuration = 0.8f,
                maxSpeechDuration = 15f,
            ),
            sampleRate = RATE,
        ),
    )

    @Volatile private var listening = false
    /** Told when someone starts or stops talking. */
    var onSpeech: (Boolean) -> Unit = {}
    private var speech = false

    private fun notice(now: Boolean) {
        if (now != speech) {
            speech = now
            onSpeech(now)
        }
    }
    private var loop: Thread? = null

    /** Takes 16 kHz audio and returns whatever sentences have just ended. */
    fun feed(samples: FloatArray): List<String> {
        vad.acceptWaveform(samples)
        notice(vad.isSpeechDetected())
        val heard = mutableListOf<String>()
        while (!vad.empty()) {
            val speech = vad.front().samples
            vad.pop()
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(speech, RATE)
                recognizer.decode(stream)
                val text = recognizer.getResult(stream).text.trim()
                if (worthAnswering(text)) heard += text
            } finally {
                stream.release()
            }
        }
        return heard
    }

    /** Listens until [stop]. While [deaf] is true (Jason is talking) the audio is thrown away. */
    @SuppressLint("MissingPermission")
    fun start(deaf: () -> Boolean, heard: (String) -> Unit, failed: () -> Unit) {
        if (listening) return
        loop?.join()
        listening = true
        loop = thread(name = "ears") {
            var mic: AudioRecord? = null
            try {
                val smallest = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                mic = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(smallest * 2, RATE),
                )
                mic.startRecording()
                val buffer = ShortArray(512)
                var deafUntil = 0L
                vad.reset()
                while (listening) {
                    val read = mic.read(buffer, 0, buffer.size)
                    check(read >= 0) { "Microphone error $read" }
                    // A moment longer than Jason talks, so that he does not hear his own echo.
                    if (deaf()) deafUntil = System.currentTimeMillis() + 600
                    if (System.currentTimeMillis() < deafUntil) {
                        vad.reset()
                        notice(false)
                        continue
                    }
                    feed(FloatArray(read) { buffer[it] / 32768f }).forEach(heard)
                }
            } catch (e: Exception) {
                listening = false
                failed()
            } finally {
                mic?.release()
            }
        }
    }

    fun stop() {
        listening = false
    }

    fun release() {
        stop()
        loop?.join()
        vad.release()
        recognizer.release()
    }
}
