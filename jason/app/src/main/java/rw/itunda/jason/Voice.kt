package rw.itunda.jason

import android.content.Context
import android.speech.tts.TextToSpeech
import com.k2fsa.sherpa.onnx.OfflineTts
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Jason speaking, in English or Korean, with the bundled voice. A phone where that voice fails
 * falls back to Android's built-in one.
 */
class Voice(private val context: Context) {
    private val worker = Executors.newSingleThreadExecutor()
    // Playing has its own thread, so the next sentence is made while this one is being heard.
    private val speaker = Executors.newSingleThreadExecutor()
    private val player = Player()
    /** Told what is being said and how loudly, from a background thread. */
    var onLine: (String) -> Unit = {}
    var onLevel: (Float) -> Unit = {}
    private var neural: OfflineTts? = null
    private val queued = AtomicInteger()

    /** True while there is anything still being made or played. */
    val speaking: Boolean get() = queued.get() > 0 || (systemReady && system.isSpeaking)

    private fun ExecutorService.counted(work: () -> Unit) {
        queued.incrementAndGet()
        execute {
            try {
                work()
            } finally {
                queued.decrementAndGet()
            }
        }
    }
    private val prefs = context.getSharedPreferences("voice2", Context.MODE_PRIVATE)
    @Volatile private var broken = false

    private val settings = context.getSharedPreferences("jason", Context.MODE_PRIVATE)

    // Made ahead of time, so there is no wait before them.
    private val fillers = mutableMapOf<String, FloatArray>()
    private var fillerRate = 0
    private var fillerVoice = -1
    private var turns = 0

    fun onCall(on: Boolean) {
        stop()
        player.onCall(on)
    }

    fun soften(on: Boolean) = player.soften(on)

    /** A short "mm" while he works out what to say, as people do. False if there is none ready. */
    fun think(korean: Boolean): Boolean {
        stop()
        // Another voice was picked: make these again, in that one.
        if (fillerVoice >= 0 && fillerVoice != settings.getInt("voiceNumber", DEFAULT_VOICE)) {
            fillerVoice = -1
            synchronized(fillers) { fillers.clear() }
            worker.execute { runCatching { guarded { prepareFillers() } } }
        }
        val choices = if (korean) listOf("음,", "아,") else listOf("Mm,", "Hmm,")
        val audio = synchronized(fillers) { fillers[choices[turns++ % choices.size]] } ?: return false
        val mine = player.current()
        // Not counted as speaking: it must not close the microphone while they carry on.
        speaker.execute {
            if (mine == player.current()) player.play(audio, fillerRate, mine, settings.getFloat("pitch", DEFAULT_PITCH))
        }
        return true
    }

    private fun prepareFillers() {
        val voice = load() ?: return
        val number = settings.getInt("voiceNumber", DEFAULT_VOICE)
        fillerVoice = number
        for (word in listOf("음,", "아,", "Mm,", "Hmm,")) {
            val audio = voice.speakable(word, number)
            synchronized(fillers) {
                fillers[word] = audio.samples
                fillerRate = audio.sampleRate
            }
        }
    }

    /** How long the last sentence took to make, for the speed check. */
    @Volatile var lastTiming = ""
        private set

    private var systemReady = false
    private var unsaid: String? = null
    private lateinit var system: TextToSpeech

    init {
        // A "working" mark left behind means the app died inside the speech engine.
        if (prefs.getBoolean("working", false)) {
            prefs.edit().putInt("crashes", prefs.getInt("crashes", 0) + 1).putBoolean("working", false).commit()
        }
        broken = prefs.getInt("crashes", 0) >= 3
        // The earlier English-only voice was unpacked here.
        File(context.filesDir, "voice-norman").deleteRecursively()
        system = TextToSpeech(context) { result ->
            systemReady = result == TextToSpeech.SUCCESS
            if (systemReady) unsaid?.let { speakSystem(it, after = false) }
            unsaid = null
        }
        // Load ahead of time so that the first sentence does not wait for it.
        worker.execute { runCatching { guarded { prepareFillers() } } }
    }

    /** [after] queues behind what is already being said instead of replacing it. */
    fun speak(text: String, after: Boolean = false) {
        if (!after) stop()
        if (broken) return speakSystem(text, after)
        val mine = player.current()
        worker.counted {
            for (sentence in sentences(text)) {
                if (mine != player.current()) break
                try {
                    val started = System.currentTimeMillis()
                    val audio = guarded { load()?.speakable(sentence, settings.getInt("voiceNumber", DEFAULT_VOICE)) }
                        ?: return@counted speakSystem(text, after)
                    lastTiming = "Voice: ${(System.currentTimeMillis() - started) / 100 / 10.0} s to make " +
                        "${audio.samples.size * 10 / audio.sampleRate / 10.0} s of speech."
                    prefs.edit().putInt("crashes", 0).apply()
                    val pitch = settings.getFloat("pitch", DEFAULT_PITCH)
                    speaker.counted {
                        if (mine != player.current()) return@counted
                        onLine(sentence)
                        player.play(audio.samples, audio.sampleRate, mine, pitch, onLevel)
                        onLevel(0f)
                        onLine("")
                    }
                } catch (e: Exception) {
                    broken = true
                    return@counted speakSystem(text, after)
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
        speaker.shutdown()
        system.shutdown()
    }
}
