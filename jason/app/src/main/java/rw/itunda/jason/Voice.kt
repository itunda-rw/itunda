package rw.itunda.jason

import android.content.Context
import android.speech.tts.TextToSpeech
import com.k2fsa.sherpa.onnx.OfflineTts
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Jason speaking. English uses the bundled natural voice. Korean, which that voice cannot read,
 * and any phone where it fails to load, use Android's built-in voice.
 */
class Voice(private val context: Context) {
    private val worker = Executors.newSingleThreadExecutor()
    private val player = Player()
    private var neural: OfflineTts? = null
    private val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
    @Volatile private var broken = false

    private var systemReady = false
    private var unsaid: String? = null
    private lateinit var system: TextToSpeech

    init {
        // A "working" mark left behind means the app died inside the speech engine.
        if (prefs.getBoolean("working", false)) {
            prefs.edit().putInt("crashes", prefs.getInt("crashes", 0) + 1).putBoolean("working", false).commit()
        }
        broken = prefs.getInt("crashes", 0) >= 3
        system = TextToSpeech(context) { result ->
            systemReady = result == TextToSpeech.SUCCESS
            if (systemReady) unsaid?.let { speakSystem(it, after = false) }
            unsaid = null
        }
        // Load ahead of time so that the first sentence does not wait for it.
        worker.execute { guarded { load() } }
    }

    /** [after] queues behind what is already being said instead of replacing it. */
    fun speak(text: String, after: Boolean = false) {
        if (!after) stop()
        if (broken || text.any { it in '가'..'힣' }) return speakSystem(text, after)
        val mine = player.current()
        worker.execute {
            for (sentence in sentences(text)) {
                if (mine != player.current()) break
                try {
                    val audio = guarded { load()?.generate(sentence) } ?: return@execute speakSystem(text, after)
                    prefs.edit().putInt("crashes", 0).apply()
                    player.play(audio.samples, audio.sampleRate, mine)
                } catch (e: Exception) {
                    broken = true
                    return@execute speakSystem(text, after)
                }
            }
        }
    }

    /** Marks the time spent in native speech code, so that a crash there is noticed next start. */
    private fun <T> guarded(work: () -> T): T {
        prefs.edit().putBoolean("working", true).commit()
        try {
            return work()
        } finally {
            prefs.edit().putBoolean("working", false).commit()
        }
    }

    private fun load(): OfflineTts? {
        if (broken) return null
        neural?.let { return it }
        return try {
            loadVoice(context).also { neural = it }
        } catch (e: Throwable) {
            broken = true
            null
        }
    }

    private fun speakSystem(text: String, after: Boolean) {
        if (!systemReady) {
            unsaid = text
            return
        }
        system.language = if (text.any { it in '가'..'힣' }) Locale.KOREAN else Locale.US
        system.speak(text, if (after) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, null, "jason")
    }

    fun stop() {
        unsaid = null
        player.stop()
        system.stop()
    }

    fun shutdown() {
        stop()
        worker.execute { neural?.release() }
        worker.shutdown()
        system.shutdown()
    }
}
