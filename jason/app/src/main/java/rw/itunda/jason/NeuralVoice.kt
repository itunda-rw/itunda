package rw.itunda.jason

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig

/** Which of the preset voices Jason starts with, and how much higher than recorded he talks. */
const val DEFAULT_VOICE = 1
const val DEFAULT_PITCH = 1.12f

/** Loads the bundled Supertonic voices straight from the APK. Nothing is sent anywhere. */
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

/** Korean if a good part of the sentence is Hangul, otherwise English. */
fun languageOf(sentence: String): String {
    val hangul = sentence.count { it in '가'..'힣' }
    val latin = sentence.count { it in 'a'..'z' || it in 'A'..'Z' }
    return if (hangul > 0 && hangul * 2 >= latin) "ko" else "en"
}

fun OfflineTts.speakable(sentence: String, voice: Int) = generateWithConfig(
    sentence,
    GenerationConfig(sid = voice, speed = 1.05f, numSteps = 4, extra = mapOf("lang" to languageOf(sentence))),
)

private val SENTENCE_END = Regex("(?<=[.!?])\\s+|\\n+")
private val UNSPOKEN = Regex("[\\p{So}\\p{Cs}\\x{FE0F}\\x{200D}*_#`\"]")

/** Sentences to synthesize one at a time, without emoji and marks that would be read out. */
fun sentences(text: String): List<String> =
    text.replace(UNSPOKEN, "").split(SENTENCE_END).map { it.trim() }.filter { s -> s.any { it.isLetterOrDigit() } }

/** Plays speech a sentence at a time. [stop] is quick: it takes effect between small chunks. */
class Player {
    @Volatile private var turn = 0
    private var track: AudioTrack? = null

    fun current() = turn

    private var call = false
    private var volume = 1f
    // Released on the playing thread, which may still be writing to it.
    private val old = mutableListOf<AudioTrack?>()

    /** On a call the voice goes out the way the echo canceller expects it. */
    fun onCall(on: Boolean) = synchronized(this) {
        if (call != on) {
            call = on
            track?.pause()
            track?.flush()
            old += track
            track = null
        }
        volume = 1f
    }

    /** Lower while someone may be cutting in. */
    fun soften(on: Boolean) = synchronized(this) {
        volume = if (on) 0.25f else 1f
        track?.setVolume(volume)
        Unit
    }

    fun stop() {
        turn++
        synchronized(this) {
            track?.pause()
            track?.flush()
        }
    }

    /** Call from one background thread only. Does nothing if [stop] was called since [mine]. */
    fun play(samples: FloatArray, rate: Int, mine: Int, pitch: Float, level: (Float) -> Unit = {}) {
        val out = synchronized(this) {
            old.forEach { it?.release() }
            old.clear()
            if (mine != turn) return
            (track ?: create(rate).also { track = it }).also {
                it.playbackParams = PlaybackParams().setPitch(pitch).setSpeed(1f)
                it.setVolume(volume)
                it.play()
            }
        }
        var at = 0
        while (at < samples.size && mine == turn) {
            val count = minOf(rate / 25, samples.size - at)
            // How loud this moment is, so that the mouth can follow the voice.
            level(loudness(samples, at, count))
            val wrote = out.write(samples, at, count, AudioTrack.WRITE_BLOCKING)
            if (wrote <= 0) break
            at += wrote
        }
    }

    private fun create(rate: Int): AudioTrack {
        val format = AudioFormat.Builder().setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
        val smallest = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (call) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(smallest * 2)
            .build()
    }
}

/** From 0 (silence) to 1 (mouth wide open). */
fun loudness(samples: FloatArray, from: Int, count: Int): Float {
    var sum = 0.0
    for (i in from until from + count) sum += samples[i] * samples[i]
    return minOf(1.0, kotlin.math.sqrt(sum / count.coerceAtLeast(1)) * 6).toFloat()
}
