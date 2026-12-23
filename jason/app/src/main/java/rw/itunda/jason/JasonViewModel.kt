package rw.itunda.jason

import android.app.Application
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Line(val mine: Boolean, val text: String)

class JasonViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ModelStore(app)
    private val tools = DeviceTools(app) { action -> viewModelScope.launch { pending += action } }
    private val llm = LlmEngine(app, tools)
    private val manager = Manager(app)
    private val memory = Memory(app)
    private var speech: TextToSpeech? = null
    var showManager by mutableStateOf(false)

    val downloads = mutableStateMapOf<String, DownloadState>()
    val lines = mutableStateListOf<Line>()
    val pending = mutableStateListOf<Action>()
    var active by mutableStateOf<Model?>(null); private set
    var loading by mutableStateOf<Model?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    var wifiOnly by mutableStateOf(true)
    var gpu by mutableStateOf(false)

    init {
        viewModelScope.launch {
            while (true) {
                MODELS.forEach { downloads[it.id] = withContext(Dispatchers.IO) { store.state(it) } }
                delay(1000)
            }
        }
    }

    fun download(m: Model) { error = store.start(m, wifiOnly) }
    fun cancel(m: Model) = store.cancel(m)
    fun delete(m: Model) = store.delete(m)

    fun open(m: Model) {
        if (loading != null) return
        loading = m
        error = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { llm.load(store.file(m).path, gpu, notes()) }
                lines.clear()
                pending.clear()
                active = m
            } catch (e: Exception) {
                error = "Could not load ${m.title}. ${if (gpu) "Try again with GPU off. " else ""}(${e.message})"
            } finally {
                loading = null
            }
        }
    }

    fun leave() {
        if (busy) return
        active = null
        viewModelScope.launch(Dispatchers.IO) { llm.close() }
    }

    fun newChat() {
        if (busy) return
        llm.newChat(notes())
        lines.clear()
        pending.clear()
    }

    private fun notes(): String {
        val events = manager.events().filter { it.end.isAfter(LocalDateTime.now()) }.take(10)
        return "Upcoming events:\n" + events.joinToString("\n") { "${it.start.toLocalDate()} ${it.line()}" }.ifEmpty { "none" } +
            "\nOpen to-dos:\n" + memory.tasks.take(15).joinToString("\n").ifEmpty { "none" } +
            "\nAbout the user:\n" + memory.facts.takeLast(15).joinToString("\n").ifEmpty { "nothing yet" }
    }

    /** Shows today's briefing and reads it aloud. Needs no model. */
    fun brief() {
        if (busy) return
        val text = manager.briefing()
        lines += Line(false, text)
        val ready = speech
        if (ready != null) {
            ready.speak(text, TextToSpeech.QUEUE_FLUSH, null, "brief")
        } else {
            speech = TextToSpeech(getApplication()) { status ->
                if (status == TextToSpeech.SUCCESS) speech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "brief")
            }
        }
    }

    fun send(text: String) {
        if (busy || text.isBlank()) return
        busy = true
        lines += Line(true, text.trim())
        lines += Line(false, "")
        val reply = lines.lastIndex
        viewModelScope.launch {
            val raw = StringBuilder()
            try {
                withContext(Dispatchers.IO) {
                    llm.send(text.trim()).collect { piece ->
                        raw.append(piece)
                        val shown = visibleText(raw.toString())
                        withContext(Dispatchers.Main) { lines[reply] = Line(false, shown) }
                    }
                }
            } catch (e: CancellationException) {
                if (lines.getOrNull(reply)?.text.isNullOrEmpty()) lines[reply] = Line(false, "Stopped.")
            } catch (e: Exception) {
                lines[reply] = Line(false, "Something went wrong. Tap New chat and try again. (${e.message})")
            } finally {
                busy = false
            }
        }
    }

    fun stop() = llm.stop()

    fun confirm(a: Action) {
        pending -= a
        lines += Line(false, tools.perform(a))
        // A new event may need a reminder sooner than the next planned wake-up.
        viewModelScope.launch(Dispatchers.IO) { manager.run() }
    }

    fun dismiss(a: Action) { pending -= a }

    override fun onCleared() {
        speech?.shutdown()
        if (!busy) llm.close()
    }
}
