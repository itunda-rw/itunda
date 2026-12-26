package rw.itunda.jason

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The model stays in memory this long after the last free chat, then makes room. */
private const val IDLE = 5 * 60_000L
/** And this long after you leave the app. */
private const val AWAY = 60_000L

/**
 * Everything Jason does. The manager work is plain code and instant. The model is only loaded for
 * free chat. The screen draws [screen] and passes taps back.
 */
class Brain(app: Application) : AndroidViewModel(app) {
    private val store = ModelStore(app)
    private val manager = Manager(app)
    private val memory = Memory(app)
    private val journal = Journal(app)
    private val chat = ChatLog(app)
    private val tools = DeviceTools(app)
    private val llm = LlmEngine(app)
    private val prefs = app.getSharedPreferences("jason", Context.MODE_PRIVATE)
    private val model = MODELS.first()

    val screen = MutableStateFlow("")

    private val pending = mutableListOf<Action>()
    private var setupChoice: Pair<String, String>? = null
    private var status = ""
    private var progress = -1
    private var busy = false
    private var composing = 0
    private var writing: Job? = null
    private var visible = false
    private var quoteNext: String? = null
    private var about: String? = null
    /** Words for the model that are waiting for it to be downloaded. */
    private var waiting: String? = null
    private var downloading: Job? = null
    private var unloading: Job? = null
    private var lastChat = 0L
    private var lastSpeed = "No free chat answer yet."
    /** Only one thing at a time may touch the model. */
    private val lock = Mutex()
    private val inbox = Inbox(viewModelScope, ready = { !busy }, free = { pending.isEmpty() }) { read(it) }

    init {
        Reach.onReply = { text -> viewModelScope.launch { text(text) } }
        store.deleteRetired()
        if (prefs.getBoolean("waking", false)) {
            prefs.edit().remove("waking").putInt("wakeFails", prefs.getInt("wakeFails", 0) + 1).apply()
        }
        if (!prefs.getBoolean("introduced", false)) {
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
                if (getApplication<Application>().canReadCalendar()) "Thank you. Tap 📋 to see your day, or just message me."
                else "I can't see your calendar yet. You can allow it in Android Settings.",
            )
        }
    }

    fun onScreen(on: Boolean) {
        visible = on
        unloading?.cancel()
        if (!on) return unloadAfter(AWAY)
        unloadAfter(IDLE)
        publish()
        val reply = chat.waiting
        if (reply != null) {
            chat.waiting = null
            text(reply)
            return
        }
        if (!prefs.getBoolean("introduced", false) || pending.isNotEmpty() || busy) return
        val question = journal.takeDue(LocalDateTime.now())
        val today = LocalDate.now().toString()
        if (getApplication<Application>().canReadCalendar() && prefs.getString("greeted", "") != today) {
            prefs.edit().putString("greeted", today).apply()
            showBrief(tomorrow = LocalTime.now().hour >= 20)
        }
        question?.let {
            journal.record("(nothing yet)", it, LocalDateTime.now())
            lastChat = 0
            say(it)
        }
    }

    /** Typed in the chat, or in a reply to a notification. */
    fun text(words: String, quote: String = "", quoteMine: Boolean = false) {
        val note = Note(words, quote.ifBlank { null }, quoteMine)
        chat.add(mine = true, text = note.text, quote = note.quote, quoteMine = note.quoteMine)
        publish()
        // Requests are done at once. Small talk waits a moment for the rest of it.
        if (note.quote == null && !busy && actionable(words)) hear(words) else inbox.add(note)
    }

    fun typing() = inbox.typing()

    private fun answers(text: String): String = text.trim().lowercase().trimEnd('.', '!', '?', '。', ',')

    private fun actionable(text: String): Boolean {
        val word = answers(text)
        return (pending.isNotEmpty() && (word in YES || word in NO)) || quick(text) != null ||
            planIn(text, LocalDateTime.now()) != null || factIn(text) != null
    }

    private fun read(notes: List<Note>) {
        val (requests, talk) = notes.partition { actionable(it.text) }
        if (talk.isEmpty()) {
            inbox.defer(requests.drop(1))
            hear(requests.first().text)
        } else {
            inbox.defer(requests)
            about = talk.lastOrNull { it.quote != null }?.let {
                "(This answers ${if (it.quoteMine) "their own earlier" else "your earlier"} message: \"${it.quote}\")\n"
            }
            quoteNext = pointOf(talk.map { it.text })
            hear(talk.joinToString("\n") { it.text })
        }
        inbox.poke()
    }

    private fun hear(text: String) {
        journal.notice(text, LocalDateTime.now())
        val word = answers(text)
        if (pending.isNotEmpty() && word in YES) return answer(true)
        if (pending.isNotEmpty() && word in NO) return answer(false)
        pending.clear()
        when (val request = quick(text)) {
            is Quick.Timer -> offer(Action.Timer(request.seconds, ""))
            is Quick.Alarm -> offer(Action.Alarm(request.hour, request.minute, ""))
            Quick.Today -> showBrief(tomorrow = false)
            Quick.Tomorrow -> showBrief(tomorrow = true)
            Quick.Speed -> speedReport()
            is Quick.Event -> offer(Action.Event(request.title, dateFor(request.day, request.time), 60))
            is Quick.Remember -> {
                memory.remember(request.fact)
                changed("Okay, I'll remember that.")
            }
            is Quick.AddTask -> {
                memory.addTask(request.task)
                changed("Added to your to-do list.")
            }
            is Quick.Done -> changed(memory.completeTask(request.words)?.let { "Nice. I ticked off $it." } ?: "I couldn't find that one on your list.")
            Quick.Tasks -> say(memory.tasks.joinToString("\n").ifEmpty { "Your to-do list is empty." })
            is Quick.Briefing -> {
                manager.prefs = if (request.morning) manager.prefs.copy(morning = request.time) else manager.prefs.copy(evening = request.time)
                say("Okay, your ${if (request.morning) "morning" else "evening"} briefing is at ${request.time.format(CLOCK_FORMAT)}.")
            }
            is Quick.Lead -> {
                manager.prefs = manager.prefs.copy(leadMinutes = request.minutes.coerceIn(5, 240))
                say("Okay, I'll remind you ${manager.prefs.leadMinutes} minutes before.")
            }
            is Quick.Reminders -> {
                manager.enabled = request.on
                say(if (request.on) "Reminders are on." else "Reminders are off.")
            }
            Quick.Learned -> say(
                memory.facts.takeLast(8).joinToString("\n").ifEmpty { "Nothing yet. Tell me what you like, and I'll remember." },
            )
            Quick.ForgetChats -> {
                chat.clear()
                journal.clear()
                lastChat = 0
                say("Okay, I've forgotten what we talked about.")
            }
            Quick.ForgetLast -> say(
                memory.facts.lastOrNull()?.let {
                    memory.forget(it)
                    "Okay, I forgot: $it"
                } ?: "There's nothing to forget.",
            )
            null -> understand(text)
        }
    }

    /** Plans and facts are picked up by plain code; everything else is free chat. */
    private fun understand(text: String) {
        val plan = planIn(text, LocalDateTime.now())
        val fact = if (plan == null) factIn(text) else null
        when {
            plan != null -> offer(Action.Event(plan.title, plan.start, 60))
            fact != null -> {
                memory.remember(fact)
                changed(if (languageOf(fact) == "ko") "알겠어. 기억할게." else "Got it. I'll remember that.")
            }
            else -> ask(text)
        }
    }

    private fun dateFor(day: String, time: LocalTime): LocalDateTime {
        val today = LocalDate.now()
        val date = when (day) {
            "today" -> today
            "tomorrow" -> today.plusDays(1)
            "" -> if (time.isAfter(LocalTime.now())) today else today.plusDays(1)
            else -> today.with(TemporalAdjusters.next(DayOfWeek.valueOf(day.uppercase())))
        }
        return date.atTime(time)
    }

    private fun showBrief(tomorrow: Boolean) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { if (tomorrow) manager.evening() else manager.briefing() }
            say("${if (tomorrow) "Tomorrow" else "Your day"}\n$text")
        }
    }

    private fun changed(reply: String) {
        lastChat = 0 // the notes changed, so the next chat reads them again
        say(reply)
    }

    private fun offer(action: Action) {
        pending += action
        say(action.question)
    }

    private fun answer(yes: Boolean) {
        val action = pending.firstOrNull() ?: return
        // Android will not let an app open the clock from the background.
        if (yes && !visible && (action is Action.Timer || action is Action.Alarm)) {
            say("Open me and tap Yes, and I'll set it.")
            return
        }
        pending.removeFirst()
        if (yes) {
            val result = tools.perform(action)
            viewModelScope.launch(Dispatchers.IO) { manager.run() }
            changed(result)
        } else say("Okay, I won't.")
        inbox.poke()
    }

    /** The form on the Today screen is its own confirmation. [start] is like 2026-12-27T15:00. */
    fun addEvent(title: String, start: String) {
        val at = parseStamp(start)
        if (title.isBlank() || at == null) return say("I need a name and a time for that.")
        val result = tools.perform(Action.Event(title.trim(), at, 60))
        viewModelScope.launch(Dispatchers.IO) { manager.run() }
        changed(result)
    }

    fun addTask(task: String) {
        if (task.isBlank()) return
        memory.addTask(task)
        lastChat = 0
        publish()
    }

    fun finishTask(task: String) {
        memory.removeTask(task)
        lastChat = 0
        publish()
    }

    fun forget(fact: String) {
        memory.forget(fact)
        lastChat = 0
        publish()
    }

    /** Free chat. Loads the model first if it is not in memory. */
    private fun ask(text: String) {
        if (busy) return inbox.defer(listOf(Note(text)))
        if (store.state(model) != DownloadState.Ready) return download(text)
        if (prefs.getInt("wakeFails", 0) >= 3) {
            prefs.edit().putInt("wakeFails", 2).apply()
            return say("Free chat closed me a few times. Close other apps, then send that again.")
        }
        busy = true
        unloading?.cancel()
        publish()
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val prompt = about.orEmpty() + text
            about = null
            try {
                val raw = lock.withLock {
                    withContext(Dispatchers.IO) {
                        if (!llm.loaded) wake() else if (System.currentTimeMillis() - lastChat > 30 * 60_000) llm.newChat(notes())
                        lastChat = System.currentTimeMillis()
                        val out = StringBuilder()
                        try {
                            llm.send(prompt).collect { out.append(it.toString()) }
                        } catch (e: Exception) {
                            ensureActive()
                            // The chat grew too long. Start over and ask once more.
                            llm.newChat(notes())
                            out.clear()
                            llm.send(prompt).collect { out.append(it.toString()) }
                        }
                        out.toString()
                    }
                }
                lastChat = System.currentTimeMillis()
                lastSpeed = "My last free chat answer took ${(lastChat - started + 500) / 1000} seconds."
                val reply = honest(plain(raw)).ifEmpty { if (raw.isBlank()) "" else cannotDoThat(languageOf(text) == "ko") }
                if (reply.isEmpty()) say("Sorry, can you say that another way?")
                else {
                    journal.record(text, reply, LocalDateTime.now())
                    say(reply)
                }
            } catch (e: Exception) {
                ensureActive()
                lastChat = 0
                say("Free chat isn't working right now. Close other apps and try again.")
            } finally {
                busy = false
                setStatus("", -1)
                unloadAfter(if (visible) IDLE else AWAY)
                inbox.poke()
            }
        }
    }

    private suspend fun wake() {
        withContext(Dispatchers.Main) { setStatus("생각 켜는 중…", -1) }
        // Left behind if the app dies while loading.
        prefs.edit().putBoolean("waking", true).commit()
        try {
            llm.load(store.file(model).path, notes())
            prefs.edit().remove("wakeFails").apply()
        } finally {
            prefs.edit().remove("waking").apply()
            withContext(Dispatchers.Main) { setStatus("", -1) }
        }
    }

    private fun download(text: String) {
        waiting = text
        if (downloading?.isActive == true) return say("I'm still downloading. I'll answer when it's done.")
        setupChoice = "download" to "Download ${"%.1f".format(Locale.US, model.approxBytes / 1e9)} GB"
        say("For free chat I need to download my language model once. Everything else works without it.")
    }

    private fun startDownload() {
        setupChoice = null
        if (downloading?.isActive == true) return publish()
        downloading = viewModelScope.launch {
            store.start(model)?.let {
                setStatus("", -1)
                return@launch say(it)
            }
            while (true) {
                when (val state = withContext(Dispatchers.IO) { store.state(model) }) {
                    is DownloadState.Running -> setStatus(
                        if (state.waiting) "Waiting for the internet." else "Downloading…",
                        (state.done * 100 / state.total).toInt().coerceIn(0, 100),
                    )
                    is DownloadState.Failed -> {
                        store.cancel(model)
                        setStatus("", -1)
                        return@launch say("The download stopped. ${state.reason}")
                    }
                    DownloadState.Missing -> return@launch setStatus("", -1)
                    DownloadState.Ready -> break
                }
                delay(1000)
            }
            setStatus("", -1)
            waiting?.let {
                waiting = null
                ask(it)
            }
        }
    }

    /** Gives the memory back to the phone when nobody is chatting. */
    private fun unloadAfter(millis: Long) {
        unloading?.cancel()
        unloading = viewModelScope.launch {
            delay(millis)
            lock.withLock { withContext(Dispatchers.IO) { llm.close() } }
        }
    }

    fun choose(id: String) {
        when (id) {
            "yes" -> answer(true)
            "no" -> answer(false)
            "download" -> startDownload()
        }
        publish()
    }

    private fun speedReport() {
        val app = getApplication<Application>()
        val memoryInfo = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        fun gb(bytes: Long) = "%.1f".format(Locale.US, bytes / 1e9)
        val saving = app.getSystemService(PowerManager::class.java).isPowerSaveMode
        say(
            listOf(
                "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
                "Memory: ${gb(memoryInfo.availMem)} GB free of ${gb(memoryInfo.totalMem)} GB",
                "Battery saver: ${if (saving) "ON" else "off"}",
                if (llm.loaded) "Free chat model: in memory" else "Free chat model: not loaded",
                lastSpeed,
            ).joinToString("\n"),
        )
    }

    /** Jason's answer arrives a bubble at a time, like someone typing. */
    private fun say(text: String) {
        var quote = quoteNext
        quoteNext = null
        val parts = bubbles(text)
        if (!visible && prefs.getBoolean("introduced", false)) {
            // Away from the app they all arrive now, so the notification is complete.
            Reach.message(getApplication(), text)
            return publish()
        }
        composing++
        val before = writing
        writing = viewModelScope.launch {
            before?.join()
            parts.forEachIndexed { i, part ->
                if (i > 0) delay((250L + part.length * 20L).coerceAtMost(1200))
                chat.add(mine = false, text = part, quote = quote, quoteMine = true)
                quote = null
                publish()
            }
            composing--
            publish()
        }
    }

    private fun setStatus(text: String, percent: Int) {
        status = text
        progress = percent
        publish()
    }

    private fun notes(): String = "Upcoming events:\n" +
        manager.upcoming().take(3).joinToString("\n") { "${it.start.toLocalDate()} ${it.line()}" }.ifEmpty { "none" } +
        "\nOpen to-dos:\n" + memory.tasks.take(3).joinToString("\n").ifEmpty { "none" } +
        "\nAbout the user:\n" + memory.facts.takeLast(3).joinToString("\n").ifEmpty { "nothing yet" } +
        "\nEarlier talk:\n" + journal.recent(LocalDateTime.now()).ifEmpty { "none" }

    /** Today and tomorrow, for the Today screen. */
    private fun today(): JSONObject {
        val today = LocalDate.now()
        val events = JSONArray()
        manager.events().filter { !it.start.toLocalDate().isAfter(today.plusDays(1)) && it.end.isAfter(LocalDateTime.now()) }
            .sortedBy { it.start }
            .forEach {
                val day = if (it.start.toLocalDate().isAfter(today)) "내일" else "오늘"
                events.put(JSONObject().put("day", day).put("line", it.line()))
            }
        return JSONObject().put("events", events).put("tasks", JSONArray(memory.tasks))
            .put("facts", JSONArray(memory.facts))
    }

    fun publish() {
        val choices = JSONArray()
        fun add(id: String, label: String) = choices.put(JSONObject().put("id", id).put("label", label))
        if (pending.isNotEmpty() && !busy) {
            add("yes", "Yes")
            add("no", "No")
        } else setupChoice?.let { add(it.first, it.second) }
        screen.value = JSONObject()
            .put("chat", chat.all()).put("typing", busy || composing > 0)
            .put("status", status).put("progress", progress)
            .put("choices", choices).put("today", today())
            .toString()
    }

    override fun onCleared() {
        Reach.onReply = null
        // Closing while it is writing would crash, and the process is going anyway.
        if (!busy) llm.close()
    }

    private companion object {
        val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        val YES = setOf("yes", "yes please", "네 좋아요", "네네", "yeah", "yep", "ok", "okay", "sure", "do it", "네", "응", "좋아")
        val NO = setOf("no", "nope", "cancel", "don't", "아니", "아니요", "취소")
    }
}
