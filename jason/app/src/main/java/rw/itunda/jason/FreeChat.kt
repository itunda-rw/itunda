package rw.itunda.jason

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A sentence, or a long enough first phrase, ready to be spoken. */
private val SPOKEN_END = Regex("[.!?。？！]+(\\s|$)|\\n|(?<=.{12}),\\s")

/**
 * The model while it is in memory: loads it when wanted, asks it, and lets it go.
 * [notes] is read for each new chat; [status] shows what is taking a while.
 */
class FreeChat(
    context: Context,
    private val scope: CoroutineScope,
    private val path: () -> String,
    private val prefs: SharedPreferences,
    private val notes: () -> String,
    private val status: (String) -> Unit,
) {
    private val llm = LlmEngine(context)
    /** Only one thing at a time may touch the model. */
    private val lock = Mutex()
    private var lastChat = 0L
    private var unloading: Job? = null

    val loaded: Boolean get() = llm.loaded

    /** What it was told has changed, so the next message starts a new chat. */
    fun forget() {
        lastChat = 0
    }

    /** Loads it ahead of the first question, able to see if [eyes]. */
    suspend fun warm(eyes: Boolean) = lock.withLock { withContext(Dispatchers.IO) { prepare(eyes) } }

    /**
     * The whole reply. With [spoken] given, each finished sentence is handed over as it is written,
     * and the second value says how far into the reply that got.
     */
    suspend fun reply(
        prompt: String,
        photo: String? = null,
        dropped: () -> Boolean = { false },
        spoken: (suspend (String) -> Unit)? = null,
    ): Pair<String, Int> = lock.withLock {
        withContext(Dispatchers.IO) {
            prepare(eyes = photo != null)
            if (System.currentTimeMillis() - lastChat > 30 * 60_000 || photo != null && llm.holdsPicture) llm.newChat(notes())
            lastChat = System.currentTimeMillis()
            val out = StringBuilder()
            var said = 0
            suspend fun stream() = llm.send(prompt, photo).collect { piece ->
                out.append(piece)
                if (spoken == null || dropped()) return@collect
                val end = SPOKEN_END.findAll(out, said).lastOrNull()?.range?.last?.plus(1) ?: return@collect
                val part = out.substring(said, end)
                said = end
                withContext(Dispatchers.Main) { spoken(part) }
            }
            try {
                stream()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (!dropped()) {
                    // The chat grew too long. Start over and ask once more.
                    llm.newChat(notes())
                    out.clear()
                    said = 0
                    stream()
                }
            }
            lastChat = System.currentTimeMillis()
            out.toString() to said
        }
    }

    /** Only call with the lock held, off the main thread. */
    private suspend fun prepare(eyes: Boolean) {
        if (!llm.loaded) wake()
        if (eyes && !llm.sees) {
            // Counted before trying, so that a crash while opening them is remembered.
            prefs.edit().putInt("photoStrikes", prefs.getInt("photoStrikes", 0) + 1).commit()
            llm.load(path(), notes(), vision = true)
            prefs.edit().remove("photoStrikes").apply()
            lastChat = System.currentTimeMillis()
        }
    }

    private suspend fun wake() {
        withContext(Dispatchers.Main) { status("생각 켜는 중…") }
        // Left behind if the app dies while loading.
        prefs.edit().putBoolean("waking", true).commit()
        try {
            llm.load(path(), notes())
            prefs.edit().remove("wakeFails").apply()
            lastChat = System.currentTimeMillis()
        } finally {
            prefs.edit().remove("waking").apply()
            withContext(Dispatchers.Main) { status("") }
        }
    }

    /** Only stops a reply being written now. */
    fun stop() = llm.stop()

    /** Stays loaded until [unloadAfter] is called again. */
    fun stay() {
        unloading?.cancel()
    }

    /** Gives the memory back to the phone when nobody needs it. */
    fun unloadAfter(millis: Long) {
        unloading?.cancel()
        unloading = scope.launch {
            delay(millis)
            lock.withLock { withContext(Dispatchers.IO) { llm.close() } }
        }
    }

    fun close() = llm.close()
}
