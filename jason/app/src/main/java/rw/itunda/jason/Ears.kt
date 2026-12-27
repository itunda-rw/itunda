package rw.itunda.jason

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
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
/** Quiet, in seconds, that counts as having finished speaking. */
const val END_SILENCE = 0.45f
/** How long after Jason stops talking the microphone stays shut, so he does not hear himself. */
private const val ECHO_TAIL = 300L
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
class Ears(context: Context, private val model: File, private val tokens: File) {
    private fun setup(language: String) = OfflineRecognizerConfig(
        modelConfig = OfflineModelConfig(
            senseVoice = OfflineSenseVoiceModelConfig(model = model.path, language = language),
            tokens = tokens.path,
            // He is not thinking while he listens, so this can have the fast cores.
            numThreads = 4,
        ),
    )
    private val recognizer = OfflineRecognizer(config = setup(""))

    /** How long the last words took to write down, for the speed check. */
    @Volatile var lastDecode = 0L
        private set
    /** How the last words sounded, or null. */
    @Volatile var tone: String? = null
        private set
    /** The tags as they came, for the tests and the speed check. */
    @Volatile var tags = ""
        private set
    private val loudness = Loudness()
    private val vad = Vad(
        assetManager = context.assets,
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = "ears/silero_vad.onnx",
                // Long enough to take a breath, short enough that he does not leave you waiting.
                minSilenceDuration = END_SILENCE,
                maxSpeechDuration = 15f,
            ),
            sampleRate = RATE,
        ),
    )

    @Volatile private var listening = false
    /** Takes effect the next time [start] is called. */
    var onCall = false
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
            val started = System.currentTimeMillis()
            var (text, language) = write(speech)
            // Short phrases are sometimes taken for Japanese or Chinese. Try again as Korean.
            if (language.isNotEmpty() && "ko" !in language && "en" !in language) {
                recognizer.setConfig(setup("ko"))
                text = write(speech).first
                recognizer.setConfig(setup(""))
            }
            lastDecode = System.currentTimeMillis() - started
            if (worthAnswering(text)) heard += text
        }
        return heard
    }

    private fun write(speech: FloatArray): Pair<String, String> {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(speech, RATE)
            recognizer.decode(stream)
            val result = recognizer.getResult(stream)
            tags = "${result.emotion} ${result.event}".trim()
            val level = loudness.of(speech)
            tone = toneOf(result.emotion, result.event) ?: level
            return result.text.trim() to result.lang
        } finally {
            stream.release()
        }
    }

    /** Listens until [stop]. While [deaf] is true (Jason is talking) the audio is thrown away. */
    @SuppressLint("MissingPermission")
    fun start(deaf: () -> Boolean, heard: (String) -> Unit, failed: () -> Unit) {
        if (listening) return
        val call = onCall
        loop?.join()
        listening = true
        loop = thread(name = "ears") {
            var mic: AudioRecord? = null
            var echo: AcousticEchoCanceler? = null
            try {
                val smallest = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                mic = AudioRecord(
                    // On a call the phone takes its own speaker out of what the microphone hears.
                    if (call) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(smallest * 2, RATE),
                )
                if (call && AcousticEchoCanceler.isAvailable()) {
                    echo = AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true }
                }
                mic.startRecording()
                val buffer = ShortArray(512)
                var deafUntil = 0L
                vad.reset()
                while (listening) {
                    val read = mic.read(buffer, 0, buffer.size)
                    check(read >= 0) { "Microphone error $read" }
                    // A moment longer than Jason talks, but not so long that your first word is lost.
                    if (deaf()) deafUntil = System.currentTimeMillis() + ECHO_TAIL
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
                echo?.release()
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
