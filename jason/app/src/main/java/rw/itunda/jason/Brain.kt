package rw.itunda.jason

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Everything Jason says and does. The screen only draws [screen] and passes taps back. */
class Brain(app: Application) : AndroidViewModel(app) {
    private val store = ModelStore(app)
    private val manager = Manager(app)
    private val memory = Memory(app)
    private val prefs = app.getSharedPreferences("jason", Context.MODE_PRIVATE)
    private val tools = DeviceTools(app) { action -> viewModelScope.launch { pending += action } }
    private val llm = LlmEngine(app, tools)

    val screen = MutableStateFlow("")
    var micAvailable = false

    private var bubble = ""
    private var heard = ""
    private var status = ""
    private var progress = -1
    private var story: JSONObject? = null
    private var listening = false
    private var talking = false
    private var busy = false
    private var loaded = false
    private var lastChat = 0L
    private val pending = mutableListOf<Action>()
    private var setupChoice: Pair<String, String>? = null
    private var brainJob: Job? = null
    private var speech: TextToSpeech? = null
    private var speechReady = false
    private var unsaid: String? = null

    init {
        speech = TextToSpeech(app) { result ->
            speechReady = result == TextToSpeech.SUCCESS
            if (speechReady) unsaid?.let(::speak)
        }
        if (prefs.getBoolean("introduced", false)) begin()
        else {
            setupChoice = "allow" to "Yes, go ahead"
            say("Hi, I'm Jason. I'll look after your day.\nMay I see your calendar and send you reminders?")
        }
    }

    /** Called after Android's permission questions, whatever the answers were. */
    fun onPermissions() {
        setupChoice = null
        val first = !prefs.getBoolean("introduced", false)
        prefs.edit().putBoolean("introduced", true).apply()
        manager.enabled = true
        if (first) {
            say(
                if (getApplication<Application>().canReadCalendar()) "Thank you. Tap me any time and just tell me what you need."
                else "I can't see your calendar yet. You can allow it in Android Settings.",
            )
        }
        begin()
    }

    private fun begin() {
        if (brainJob == null) brainJob = viewModelScope.launch { getReady() }
        greetOncePerDay()
    }

    private fun greetOncePerDay() {
        val today = LocalDate.now().toString()
        if (!getApplication<Application>().canReadCalendar() || prefs.getString("greeted", "") == today) return
        prefs.edit().putString("greeted", today).apply()
        showBrief(tomorrow = LocalTime.now().hour >= 20)
    }

    private fun showBrief(tomorrow: Boolean) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { if (tomorrow) manager.evening() else manager.briefing() }
            val title = if (tomorrow) "Tomorrow" else "Your day"
            showStory(if (tomorrow) "🌙" else "☀️", title, text)
        }
    }

    fun showStory(icon: String, title: String, text: String) {
        story = JSONObject().put("icon", icon).put("title", title).put("text", text)
        publish()
        speak("$title. $text")
    }

    /** Picks a model that suits the phone, downloads it and loads it. Nothing for the user to choose. */
    private suspend fun getReady() {
        val memoryInfo = ActivityManager.MemoryInfo()
        getApplication<Application>().getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        val small = MODELS.first { it.id == "qwen3-06b" }
        var model = if (memoryInfo.totalMem > 7_000_000_000L) MODELS.first { it.id == "gemma4-e2b" } else small
        // A "loading" mark left behind means the app died while loading that model.
        if (prefs.getString("loading", null) == model.id) {
            prefs.edit().putInt("fails-${model.id}", prefs.getInt("fails-${model.id}", 0) + 1).remove("loading").apply()
        }
        if (model != small && prefs.getInt("fails-${model.id}", 0) >= 2) {
            store.delete(model)
            model = small
        }
        while (!loaded) {
            when (val state = withContext(Dispatchers.IO) { store.state(model) }) {
                DownloadState.Missing -> {
                    val problem = store.start(model, wifiOnly = true)
                    if (problem != null) return setStatus(problem, -1)
                }
                is DownloadState.Running -> {
                    val percent = (state.done * 100 / state.total).toInt().coerceIn(0, 100)
                    setupChoice = if (state.waiting) "mobile:${model.id}" to "Use mobile data" else null
                    setStatus(
                        if (state.waiting) "I need Wi-Fi to finish getting ready ($percent%)." else "Getting my brain ready… $percent%",
                        percent,
                    )
                }
                is DownloadState.Failed -> {
                    setupChoice = "retry:${model.id}" to "Try again"
                    setStatus("The download stopped. ${state.reason}", -1)
                }
                DownloadState.Ready -> {
                    setupChoice = null
                    setStatus("Waking up…", -1)
                    prefs.edit().putString("loading", model.id).commit()
                    try {
                        withContext(Dispatchers.IO) { llm.load(store.file(model).path, false, notes()) }
                        loaded = true
                        lastChat = System.currentTimeMillis()
                        prefs.edit().remove("loading").remove("fails-${model.id}").apply()
                        setStatus("", -1)
                    } catch (e: Exception) {
                        prefs.edit().remove("loading").apply()
                        if (model == small) return setStatus("I couldn't wake up. Close me and open me again. (${e.message})", -1)
                        store.delete(model)
                        model = small
                    }
                }
            }
            delay(1000)
        }
    }

    fun choose(id: String) {
        val parts = id.split(":")
        val model = MODELS.firstOrNull { it.id == parts.getOrNull(1) }
        when (parts[0]) {
            "yes" -> answer(true)
            "no" -> answer(false)
            "mobile" -> model?.let { store.start(it, wifiOnly = false) }
            "retry" -> model?.let { store.start(it, wifiOnly = true) }
        }
        setupChoice = null
        publish()
    }

    private fun answer(yes: Boolean) {
        val action = pending.removeFirstOrNull() ?: return
        if (yes) {
            val result = tools.perform(action)
            viewModelScope.launch(Dispatchers.IO) { manager.run() }
            lastChat = 0 // the schedule changed, so the next chat reads it again
            say(result)
        } else say("Okay, I won't.")
    }

    fun hear(text: String) {
        if (busy) return
        heard = text
        story = null
        listening = false
        val word = text.trim().lowercase().trimEnd('.', '!')
        if (pending.isNotEmpty() && word in YES) return answer(true)
        if (pending.isNotEmpty() && word in NO) return answer(false)
        pending.clear()
        when {
            loaded -> ask(text)
            "tomorrow" in word || "내일" in word -> showBrief(tomorrow = true)
            listOf("today", "schedule", "오늘", "일정").any { it in word } -> showBrief(tomorrow = false)
            else -> say("I'm still getting ready. For now I can tell you about today or tomorrow.")
        }
    }

    private fun ask(text: String) {
        busy = true
        bubble = "Let me see…"
        publish()
        viewModelScope.launch {
            val raw = StringBuilder()
            suspend fun stream() = llm.send(text).collect { piece ->
                raw.append(piece)
                withContext(Dispatchers.Main) {
                    bubble = plain(raw.toString()).ifEmpty { "Let me see…" }
                    publish()
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    // A fresh chat now and then keeps the time and schedule current.
                    if (System.currentTimeMillis() - lastChat > 30 * 60_000) llm.newChat(notes())
                    try {
                        stream()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (raw.isNotEmpty()) throw e
                        // Usually the chat grew too long. Start over and ask once more.
                        llm.newChat(notes())
                        stream()
                    }
                }
                lastChat = System.currentTimeMillis()
                say(pending.firstOrNull()?.question ?: plain(raw.toString()).ifEmpty { "Sorry, can you say that another way?" })
            } catch (e: CancellationException) {
                say("Okay, I stopped.")
            } catch (e: Exception) {
                lastChat = 0
                say("Sorry, something went wrong. Please ask me again.")
            } finally {
                busy = false
                publish()
            }
        }
    }

    fun tap() {
        unsaid = null
        speech?.stop()
        if (busy) llm.stop()
        story = null
        publish()
    }

    fun listening(on: Boolean) {
        listening = on
        if (on) {
            speech?.stop()
            bubble = "I'm listening."
        }
        publish()
    }

    fun say(text: String) {
        bubble = text
        story = null
        talking = true
        publish()
        speak(text)
        viewModelScope.launch {
            delay((text.length * 60L).coerceIn(1000, 8000))
            talking = false
            publish()
        }
    }

    private fun speak(text: String) {
        if (!prefs.getBoolean("voice", true)) return
        if (!speechReady) {
            unsaid = text
            return
        }
        unsaid = null
        speech?.language = if (text.any { it in '가'..'힣' }) Locale.KOREAN else Locale.US
        speech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jason")
    }

    private fun setStatus(text: String, percent: Int) {
        status = text
        progress = percent
        publish()
    }

    private fun notes(): String {
        val events = manager.upcoming().take(10)
        return "Upcoming events:\n" + events.joinToString("\n") { "${it.start.toLocalDate()} ${it.line()}" }.ifEmpty { "none" } +
            "\nOpen to-dos:\n" + memory.tasks.take(15).joinToString("\n").ifEmpty { "none" } +
            "\nAbout the user:\n" + memory.facts.takeLast(15).joinToString("\n").ifEmpty { "nothing yet" }
    }

    fun publish() {
        val choices = JSONArray()
        fun add(id: String, label: String) = choices.put(JSONObject().put("id", id).put("label", label))
        if (pending.isNotEmpty() && !busy) {
            add("yes", "Yes")
            add("no", "No")
        } else setupChoice?.let { add(it.first, it.second) }
        val (mode, expr) = when {
            busy || listening -> "Stand" to if (busy) "Thinking" else "Smile"
            pending.isNotEmpty() -> "Wave" to "Smile"
            else -> "Stand" to "Auto"
        }
        screen.value = JSONObject()
            .put("mode", mode).put("expr", expr).put("talk", talking)
            .put("bubble", bubble).put("heard", heard).put("status", status).put("progress", progress)
            .put("choices", choices).put("mic", micAvailable).put("story", story ?: JSONObject.NULL)
            .toString()
    }

    override fun onCleared() {
        speech?.shutdown()
        if (!busy) llm.close()
    }

    private companion object {
        val YES = setOf("yes", "yeah", "yep", "ok", "okay", "sure", "do it", "네", "응", "좋아")
        val NO = setOf("no", "nope", "cancel", "don't", "아니", "아니요", "취소")
    }
}
