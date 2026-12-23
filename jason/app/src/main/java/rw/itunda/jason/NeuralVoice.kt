package rw.itunda.jason

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/** Loads the bundled Piper voice. It runs on the phone; nothing is sent anywhere. */
fun loadVoice(context: Context): OfflineTts {
    // The speech engine reads real files, so the voice is copied out of the APK once.
    val dir = File(context.filesDir, "voice-norman")
    val done = File(dir, ".complete")
    if (!done.exists()) {
        copyAssets(context, "voice", dir)
        done.createNewFile()
    }
    val model = dir.listFiles()!!.first { it.name.endsWith(".onnx") }
    return OfflineTts(
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = model.path,
                    tokens = File(dir, "tokens.txt").path,
                    dataDir = File(dir, "espeak-ng-data").path,
                ),
                numThreads = 2,
            ),
        ),
    )
}

private fun copyAssets(context: Context, from: String, to: File) {
    val children = context.assets.list(from).orEmpty()
    if (children.isEmpty()) {
        context.assets.open(from).use { input -> to.outputStream().use { input.copyTo(it) } }
    } else {
        to.mkdirs()
        children.forEach { copyAssets(context, "$from/$it", File(to, it)) }
    }
}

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

    fun stop() {
        turn++
        synchronized(this) {
            track?.pause()
            track?.flush()
        }
    }

    /** Call from one background thread only. Does nothing if [stop] was called since [mine]. */
    fun play(samples: FloatArray, rate: Int, mine: Int) {
        val out = synchronized(this) {
            if (mine != turn) return
            (track ?: create(rate).also { track = it }).also { it.play() }
        }
        var at = 0
        while (at < samples.size && mine == turn) {
            val wrote = out.write(samples, at, minOf(2048, samples.size - at), AudioTrack.WRITE_BLOCKING)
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
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(smallest * 2)
            .build()
    }
}
