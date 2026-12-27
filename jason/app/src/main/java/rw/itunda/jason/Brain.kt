package rw.itunda.jason

import android.app.Application
import android.content.Context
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
    /** The language of the last thing they said, for fixed replies. */
    private var korean: Boolean
        get() = prefs.getBoolean("korean", false)
        set(value) = prefs.edit().putBoolean("korean", value).apply()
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
            say("안녕, 나 Jason이야. I'll look after your day.\n캘린더 보고 알림 보내도 돼? May I see your calendar and send you reminders?")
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
                if (getApplication<Application>().canReadCalendar()) "고마워! Thank you. Just tell me what you need, or ask \"뭐 할 수 있어?\""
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

    private fun tr(en: String, ko: String) = if (korean) ko else en

    private fun actionable(text: String): Boolean =
        (pending.isNotEmpty() && yesOrNo(text) != null) || quick(text) != null ||
            planIn(text, LocalDateTime.now()) != null || factIn(text) != null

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
        // "ok" or a time on its own says nothing about which language they are using.
        if (text.any { it in '가'..'힣' }) korean = languageOf(text) == "ko" else if (text.count { it.isLetter() } > 3) korean = false
        val yes = yesOrNo(text)
        if (pending.isNotEmpty() && yes != null) return answer(yes)
        pending.clear()
        when (val request = quick(text)) {
            is Quick.Timer -> offer(Action.Timer(request.seconds, ""))
            is Quick.Alarm -> offer(Action.Alarm(dateFor(request.day, LocalTime.of(request.hour, request.minute)), request.about, request.daily))
            is Quick.Cancel -> change(text, request.words, request.day) { Action.Cancel(it) }
            is Quick.Move -> change(text, request.words, request.day) {
                val date = dateOf(request.newDay, LocalDate.now()) ?: it.start.toLocalDate()
                Action.Move(it, date.atTime(request.time ?: it.start.toLocalTime()))
            }
            is Quick.CallIn -> {
                val at = LocalDateTime.now().plusMinutes(request.minutes.coerceIn(1, 1440).toLong())
                say(tools.perform(Action.Alarm(at, ""), korean))
            }
            is Quick.CallBefore -> {
                manager.callBefore = request.on
                say(if (request.on) tr("Okay, I'll call before your events.", "알겠어, 일정 전에는 전화할게.") else tr("Okay, I'll just message.", "알겠어, 메시지만 보낼게."))
            }
            Quick.Calls -> say(
                Calls(getApplication()).all.joinToString("\n") {
                    (if (it.daily) tr("Daily ${it.time.toLocalTime()}", "매일 ${koTime(it.time.toLocalTime())}") else if (korean) koDate(it.time) else it.time.format(CALL_FORMAT)) + if (it.about.isEmpty()) "" else " · ${it.about}"
                }.ifEmpty { tr("No calls booked.", "예약된 전화가 없어.") },
            )
            Quick.CancelCalls -> {
                Calls(getApplication()).cancelAll()
                say(tr("Okay, I cancelled all my calls.", "알겠어, 예약한 전화는 다 취소했어."))
            }
            Quick.Today -> showBrief(tomorrow = false)
            Quick.Tomorrow -> showBrief(tomorrow = true)
            Quick.Week -> showWeek()
            Quick.Help -> say(help(korean))
            Quick.Speed -> say(speedText(getApplication(), llm.loaded, lastSpeed))
            is Quick.Event -> offer(Action.Event(request.title, dateFor(request.day, request.time), 60))
            is Quick.Remember -> {
                memory.remember(request.fact)
                changed(tr("Okay, I'll remember that.", "알겠어. 기억할게."))
            }
            is Quick.AddTask -> {
                memory.addTask(request.task)
                changed(tr("Added to your to-do list.", "할 일에 넣었어."))
            }
            // "다 했어" is often just talk, so with no such to-do it is answered as talk.
            is Quick.Done -> memory.completeTask(request.words)?.let { changed(tr("Nice. I ticked off $it.", "좋아, $it 완료 처리했어.")) } ?: ask(text)
            is Quick.Forget -> {
                val fact = memory.facts.lastOrNull { it.contains(request.words, ignoreCase = true) }
                if (fact == null) ask(text) else {
                    memory.forget(fact)
                    changed(tr("Okay, I forgot: $fact", "알겠어, 잊었어: $fact"))
                }
            }
            Quick.Tasks -> say(memory.tasks.joinToString("\n").ifEmpty { tr("Your to-do list is empty.", "할 일이 없어.") })
            is Quick.Briefing -> {
                manager.prefs = if (request.morning) manager.prefs.copy(morning = request.time) else manager.prefs.copy(evening = request.time)
                say(
                    tr(
                        "Okay, your ${if (request.morning) "morning" else "evening"} briefing is at ${request.time.format(CLOCK_FORMAT)}.",
                        "알겠어, ${if (request.morning) "아침" else "저녁"} 브리핑은 ${koTime(request.time)}에 할게.",
                    ),
                )
            }
            is Quick.Lead -> {
                manager.prefs = manager.prefs.copy(leadMinutes = request.minutes.coerceIn(5, 240))
                say(tr("Okay, I'll remind you ${manager.prefs.leadMinutes} minutes before.", "알겠어, ${manager.prefs.leadMinutes}분 전에 알려줄게."))
            }
            is Quick.Reminders -> {
                manager.enabled = request.on
                say(if (request.on) tr("Reminders are on.", "알림 켰어.") else tr("Reminders are off.", "알림 껐어."))
            }
            Quick.Learned -> say(
                memory.facts.takeLast(8).joinToString("\n")
                    .ifEmpty { tr("Nothing yet. Tell me what you like, and I'll remember.", "아직 없어. 좋아하는 거 말해주면 기억할게.") },
            )
            Quick.ForgetChats -> {
                chat.clear()
                journal.clear()
                lastChat = 0
                say(tr("Okay, I've forgotten what we talked about.", "알겠어, 우리 대화는 다 잊었어."))
            }
            Quick.ForgetLast -> say(
                memory.facts.lastOrNull()?.let {
                    memory.forget(it)
                    tr("Okay, I forgot: $it", "알겠어, 잊었어: $it")
                } ?: tr("There's nothing to forget.", "잊을 게 없어."),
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
                changed(tr("Got it. I'll remember that.", "알겠어. 기억할게."))
            }
            else -> ask(text)
        }
    }

    private fun dateFor(day: String, time: LocalTime): LocalDateTime {
        val today = LocalDate.now()
        val date = when (day) {
            "today" -> today
            "tomorrow" -> today.plusDays(1)
            "dayafter" -> today.plusDays(2)
            "" -> if (time.isAfter(LocalTime.now())) today else today.plusDays(1)
            else -> today.with(TemporalAdjusters.next(DayOfWeek.valueOf(day.uppercase())))
        }
        return date.atTime(time)
    }

    private fun showBrief(tomorrow: Boolean) {
        viewModelScope.launch {
            val ko = korean && getApplication<Application>().canReadCalendar()
            say(withContext(Dispatchers.IO) { dayReply(manager, memory, ko, tomorrow) })
        }
    }

    /** Moving or cancelling starts with finding the one event meant, and always asks before doing it. */
    private fun change(said: String, words: String, day: String, action: (Event) -> Action) {
        val app = getApplication<Application>()
        if (!app.canReadCalendar()) return say(tr("Allow calendar access for Jason first.", "먼저 캘린더 권한을 허용해 줘."))
        val now = LocalDateTime.now()
        val found = findEvents(readEvents(app, now.toLocalDate().atStartOfDay(), now.plusDays(30)), words, dateOf(day, now.toLocalDate()), now)
        val first = found.firstOrNull()
        when {
            // Nothing like that in the calendar, so it was probably just talk.
            first == null -> if (day.isEmpty()) ask(said) else say(tr("I couldn't find that on your calendar.", "캘린더에서 못 찾았어."))
            found.any { it.title != first.title } || (day.isEmpty() && found.map { it.start }.distinct().size > 1 && !first.repeats) -> say(
                tr("Which one? Say its name and day.\n", "어느 거야? 이름이랑 날짜를 말해줘.\n") +
                    found.take(5).joinToString("\n") { if (korean) "${koDate(it.start)} ${it.title}" else "${it.start.format(CALL_FORMAT)} ${it.title}" },
            )
            first.repeats || first.allDay -> say(tr("That one repeats or lasts all day. Please change it in your calendar app.", "반복되거나 종일인 일정은 캘린더 앱에서 바꿔줘."))
            else -> offer(action(first))
        }
    }

    private fun showWeek() {
        val app = getApplication<Application>()
        if (!app.canReadCalendar()) return say(tr("Allow calendar access for Jason first.", "먼저 캘린더 권한을 허용해 줘."))
        viewModelScope.launch {
            val today = LocalDate.now()
            val events = withContext(Dispatchers.IO) { readEvents(app, today.atStartOfDay(), today.plusDays(7).atStartOfDay()) }
            say(weekBrief(today, events, korean))
        }
    }

    private fun changed(reply: String) {
        lastChat = 0 // the notes changed, so the next chat reads them again
        say(reply)
    }

    private fun offer(action: Action) {
        pending += action
        say(action.question(korean) + warning(action))
    }

    /** A manager says so when the time is already taken. */
    private fun warning(action: Action): String {
        val (start, minutes, except) = when (action) {
            is Action.Event -> Triple(action.start, action.minutes, -1L)
            is Action.Move -> Triple(action.to, java.time.Duration.between(action.event.start, action.event.end).toMinutes().toInt(), action.event.id)
            else -> return ""
        }
        val there = readEvents(getApplication(), start.toLocalDate().atStartOfDay(), start.toLocalDate().plusDays(1).atStartOfDay())
        val other = clashes(there, start, minutes, except).firstOrNull() ?: return ""
        return tr("\nCareful, \"${other.title}\" is at that time.", "\n근데 그 시간에 \"${other.title}\" 있어.")
    }

    private fun answer(yes: Boolean) {
        val action = pending.firstOrNull() ?: return
        // Android will not let an app open the clock from the background.
        if (yes && !visible && action is Action.Timer) {
            say(tr("Open me and tap Yes, and I'll set it.", "나를 열고 네를 눌러주면 맞춰줄게."))
            return
        }
        pending.removeFirst()
        if (yes) {
            val result = tools.perform(action, korean)
            viewModelScope.launch(Dispatchers.IO) { manager.run() }
            changed(result)
        } else say(tr("Okay, I won't.", "알겠어, 안 할게."))
        inbox.poke()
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

    fun publish() {
        val choices = JSONArray()
        fun add(id: String, label: String) = choices.put(JSONObject().put("id", id).put("label", label))
        if (pending.isNotEmpty() && !busy) {
            add("yes", tr("Yes", "네"))
            add("no", tr("No", "아니"))
        } else setupChoice?.let { add(it.first, it.second) }
        screen.value = JSONObject()
            .put("chat", chat.all()).put("typing", busy || composing > 0)
            .put("status", status).put("progress", progress)
            .put("choices", choices)
            .toString()
    }

    override fun onCleared() {
        Reach.onReply = null
        // Closing while it is writing would crash, and the process is going anyway.
        if (!busy) llm.close()
    }

    private companion object {
        val CALL_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM h:mm a", Locale.US)
        val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    }
}
