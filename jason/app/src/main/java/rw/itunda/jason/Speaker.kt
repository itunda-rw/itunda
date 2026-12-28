package rw.itunda.jason

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.speech.tts.TextToSpeech
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private const val DEFAULT_VOICE = 1
private const val DEFAULT_PITCH = 1.12f

/** The bundled Supertonic voices, read straight from the APK. Nothing is sent anywhere. */
fun loadVoice(context: Context): OfflineTts = OfflineTts(
    assetManager = context.assets,
    config = OfflineTtsConfig(
        model = OfflineTtsModelConfig(
            supertonic = OfflineTtsSupertonicModelConfig(
                durationPredictor = "voice/duration_predictor.int8.onnx",
                textEncoder = "voice/text_encoder.int8.onnx",
                vectorEstimator = "voice/vector_estimator.int8.onnx",
                vocoder = "voice/vocoder.int8.onnx",
                ttsJson = "voice/tts.json",
                unicodeIndexer = "voice/unicode_indexer.bin",
                voiceStyle = "voice/voice.bin",
            ),
            numThreads = 2,
        ),
    ),
)

fun OfflineTts.speakable(sentence: String, voice: Int) = generateWithConfig(
    sentence,
    GenerationConfig(sid = voice, speed = 1.05f, numSteps = 4, extra = mapOf("lang" to languageOf(sentence))),
)

private val SENTENCE_END = Regex("(?<=[.!?])\\s+|\\n+")
private val UNSPOKEN = Regex("[\\p{So}\\p{Cs}\\x{FE0F}\\x{200D}*_#`\"']")

/** Sentences to say one at a time, without emoji and marks that would be read out. */
fun sentences(text: String): List<String> =
    text.replace(UNSPOKEN, "").split(SENTENCE_END).map { it.trim() }.filter { s -> s.any { it.isLetterOrDigit() } }

/**
 * Jason speaking on a call, in English or Korean. It plays at alarm volume, so a wake-up is heard
 * with the media volume down. A phone where the bundled voice fails uses Android's own.
 */
class Speaker(private val context: Context, forCall: Boolean = false, guiding: Boolean = false) {
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs = context.getSharedPreferences("jason", Context.MODE_PRIVATE)
    @Volatile private var turn = 0
    private var neural: OfflineTts? = null
    private var systemReady = false
    private var unsaid: String? = null
    private val attributes = AudioAttributes.Builder()
        // On a call the phone has to know it is one, so that the microphone can cancel him out.
        .setUsage(
            when {
                forCall -> AudioAttributes.USAGE_VOICE_COMMUNICATION
                guiding -> AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
                else -> AudioAttributes.USAGE_ALARM
            },
        ).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private lateinit var system: TextToSpeech
    private val queued = AtomicInteger()
    @Volatile private var track: AudioTrack? = null
    @Volatile private var volume = 1f
    /** Called, off the main thread, when he has nothing left to say. */
    var quiet: () -> Unit = {}
    val speaking: Boolean get() = queued.get() > 0 || system.isSpeaking

    init {
        system = TextToSpeech(context) { result ->
            systemReady = result == TextToSpeech.SUCCESS
            if (systemReady) unsaid?.let { speakSystem(it) }
            unsaid = null
        }
        system.setAudioAttributes(attributes)
    }

    /** [after] adds to what he is saying, instead of replacing it. */
    fun speak(text: String, after: Boolean = false) {
        if (!after) stop()
        val mine = turn
        queued.incrementAndGet()
        worker.execute {
            // Left behind if the app dies inside the speech engine; then it is not used again for a while.
            val crashes = prefs.getInt("voiceCrashes", 0) + if (prefs.getBoolean("voicing", false)) 1 else 0
            prefs.edit().putInt("voiceCrashes", crashes).putBoolean("voicing", true).commit()
            try {
                if (mine != turn) return@execute
                if (crashes >= 3) return@execute context.mainExecutor.execute { speakSystem(text) }
                val voice = neural ?: loadVoice(context).also { neural = it }
                for (sentence in sentences(text)) {
                    if (mine != turn) break
                    val audio = voice.speakable(sentence, prefs.getInt("voiceNumber", DEFAULT_VOICE))
                    play(audio.samples, audio.sampleRate, mine)
                }
            } catch (e: Throwable) {
                context.mainExecutor.execute { speakSystem(text) }
            } finally {
                prefs.edit().putBoolean("voicing", false).commit()
                if (queued.decrementAndGet() == 0) quiet()
            }
        }
    }

    private fun play(samples: FloatArray, rate: Int, mine: Int) {
        if (samples.isEmpty()) return
        val format = AudioFormat.Builder().setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
        val smallest = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
            .setBufferSizeInBytes(smallest * 2).build()
        try {
            this.track = track
            track.setVolume(volume)
            track.playbackParams = PlaybackParams().setPitch(prefs.getFloat("pitch", DEFAULT_PITCH)).setSpeed(1f)
            track.play()
            var at = 0
            while (at < samples.size && mine == turn) {
                val wrote = track.write(samples, at, minOf(rate / 20, samples.size - at), AudioTrack.WRITE_BLOCKING)
                if (wrote <= 0) break
                at += wrote
            }
            if (mine == turn) {
                track.stop()
                Thread.sleep(250) // lets the last of it be heard
            }
        } finally {
            this.track = null
            track.release()
        }
    }

    private fun speakSystem(text: String) {
        if (!systemReady) {
            unsaid = text
            return
        }
        system.language = if (languageOf(text) == "ko") Locale.KOREAN else Locale.US
        system.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jason")
    }

    fun soften(on: Boolean) {
        volume = if (on) 0.25f else 1f
        runCatching { track?.setVolume(volume) }
    }

    fun stop() {
        soften(false)
        turn++
        unsaid = null
        system.stop()
    }

    fun shutdown() {
        stop()
        worker.execute { neural?.release() }
        worker.shutdown()
        system.shutdown()
    }
}
