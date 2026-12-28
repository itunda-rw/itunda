package rw.itunda.jason

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
class Brain(app: Application) : AndroidViewModel(app), LiveCall.Talk {
    private val store = ModelStore(app)
    private val manager = Manager(app)
    private val memory = Memory(app)
    private val journal = Journal(app)
    private val chat = ChatLog(app)
    private val tools = DeviceTools(app)
    private val prefs = app.getSharedPreferences("jason", Context.MODE_PRIVATE)
    private val model = MODELS.first()

    val screen = MutableStateFlow("")

    private val pending = mutableListOf<Action>()
    private var setupChoice: Pair<String, String>? = null
    private var status = ""
    private var progress = -1
    override var busy = false
        private set
    /** Set when they cut in on a call: the reply being written is dropped. */
    private var dropped = false
    private var composing = 0
    private var writing: Job? = null
    private var visible = false
    private var quoteNext: String? = null
    private var about: String? = null
    /** The place he just asked the travel time of. */
    private var askedPlace: String? = null
    /** Words for the model that are waiting for it to be downloaded. */
    private var waiting: String? = null
    /** The language of the last thing they said, for fixed replies. */
    override var korean: Boolean
        get() = prefs.getBoolean("korean", false)
        private set(value) = prefs.edit().putBoolean("korean", value).apply()
    private var lastSpeed = "No free chat answer yet."
    private val free = FreeChat(app, viewModelScope, { store.file(model).path }, prefs, { notes() }) { setStatus(it, -1) }
    private val downloader = ModelDownload(viewModelScope, store, model, ::setStatus, { say(it) }) {
        waiting?.let {
            waiting = null
            ask(it)
        }
    }
    private val inbox = Inbox(viewModelScope, ready = { !busy }, free = { pending.isEmpty() }) { read(it) }

    val call = LiveCall(app, viewModelScope, store, prefs, this)
    override val waitingForAnswer: Boolean get() = pending.isNotEmpty()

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
        call.onScreen(on)
        if (call.active) return publish()
        if (!on) return free.unloadAfter(AWAY)
        free.unloadAfter(IDLE)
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
            free.forget()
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
        (pending.isNotEmpty() && yesOrNo(text) != null) || quick(text) != null || (askedPlace != null && minutesIn(text) != null) ||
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

    override fun hear(words: String) = understand(words)

    private fun understand(text: String) {
        journal.notice(text, LocalDateTime.now())
        if (text.any { it in '가'..'힣' }) korean = languageOf(text) == "ko" else if (text.count { it.isLetter() } > 3) korean = false
        val yes = yesOrNo(text)
        if (pending.isNotEmpty() && yes != null) return answer(yes)
        pending.clear()
        val going = askedPlace.also { askedPlace = null }
        val minutes = minutesIn(text)
        if (going != null && minutes != null) {
            changed(manager.places.handle(PlaceAsk.Travel(going, minutes), korean))
            viewModelScope.launch(Dispatchers.IO) { manager.run() }
            return
        }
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
            Quick.Calls -> say(callList(Calls(getApplication()).all, korean))
            Quick.CancelCalls -> {
                Calls(getApplication()).cancelAll()
                say(tr("Okay, I cancelled all my calls.", "알겠어, 예약한 전화는 다 취소했어."))
            }
            Quick.Today -> showBrief(tomorrow = false)
            Quick.Tomorrow -> showBrief(tomorrow = true)
            Quick.Week -> showWeek()
            is Quick.Map -> showOnMap(getApplication(), viewModelScope, request.query, korean, ::say) { ask(text) }
            is Quick.Route -> Directions.answer(getApplication(), viewModelScope, request.ask, placeFor(manager.places.all, request.ask.to)?.travel.takeIf { request.ask.from.isEmpty() }, korean, ::say)
            Quick.Next -> say(nextText(LocalDateTime.now(), manager.upcoming(), korean) { manager.places.forEvent(it)?.travel })
            Quick.Help -> say(help(korean))
            Quick.Speed -> say(speedText(getApplication(), free.loaded, call.timing + lastSpeed))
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
            is Quick.Briefing, is Quick.Lead, is Quick.Ready, is Quick.Reminders, is Quick.CallBefore ->
                say(settingReply(manager, request, korean))
            is Quick.Places -> {
                changed(manager.places.handle(request.ask, korean))
                viewModelScope.launch(Dispatchers.IO) { manager.run() }
            }
            Quick.Learned -> say(
                memory.facts.takeLast(8).joinToString("\n")
                    .ifEmpty { tr("Nothing yet. Tell me what you like, and I'll remember.", "아직 없어. 좋아하는 거 말해주면 기억할게.") },
            )
            Quick.ForgetChats -> {
                chat.clear()
                journal.clear()
                free.forget()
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

    private fun showBrief(tomorrow: Boolean) {
        viewModelScope.launch {
            val ko = korean && getApplication<Application>().canReadCalendar()
            say(withContext(Dispatchers.IO) { dayReply(manager, memory, ko, tomorrow) })
        }
    }

    /** Moving or cancelling starts with finding the one event meant, and always asks before doing it. */
    private fun change(said: String, words: String, day: String, action: (Event) -> Action) {
        when (val found = lookUp(getApplication(), words, day, korean)) {
            is Found.One -> offer(action(found.event))
            is Found.Reply -> say(found.text)
            Found.Talk -> ask(said)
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
        free.forget() // the notes changed, so the next chat reads them again
        say(reply)
    }

    private fun offer(action: Action) {
        pending += action
        say(action.question(korean) + clashWarning(getApplication(), action, korean))
    }

    override fun confirm(yes: Boolean) {
        answer(yes)
        publish()
    }

    override fun abandon() {
        if (!busy) return
        dropped = true
        free.stop()
    }

    override fun look(photo: String, words: String) = ask(words, photo)

    override fun changed() = publish()
    override fun started(video: Boolean) {
        free.forget() // so the next chat knows it is a call
        free.stay()
        publish()
        // Loaded while the call connects, so the first answer is not left waiting for it.
        if (store.state(model) != DownloadState.Ready) return
        viewModelScope.launch {
            try {
                free.warm(eyes = video && prefs.getInt("photoStrikes", 0) < 2)
            } catch (e: Exception) {
                ensureActive()
                setStatus("", -1)
            }
        }
    }

    override fun ended(video: Boolean, seconds: Long) {
        free.forget()
        // Kept in the chat, the way a messaging app lists calls.
        val name = if (video) "📹 영상통화" else "📞 음성통화"
        chat.add(mine = true, text = "$name %d:%02d".format(seconds / 60, seconds % 60))
        publish()
        // Eyes are let go straight away; the rest when nobody is chatting.
        free.unloadAfter(if (video) 0 else if (visible) IDLE else AWAY)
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
            if (action is Action.Event) askTravel(action.title)
        } else say(tr("Okay, I won't.", "알겠어, 안 할게."))
        inbox.poke()
    }

    private fun askTravel(title: String) {
        if (placeFor(manager.places.all, title)?.travel != null || Regex("통화|\\bcall\\b", RegexOption.IGNORE_CASE).containsMatchIn(title)) return
        askedPlace = title
        val ask = tr("How long should I allow to get there? Say like \"40 minutes\".", "거기까지 얼마나 잡을까? \"40분\"처럼 말해주면 출발 시간 챙길게.")
        viewModelScope.launch { say(Directions.estimate(getApplication(), title, korean)?.let { "$it $ask" } ?: ask) }
    }

    /** Free chat. Loads the model first if it is not in memory. On a call it is spoken as it is written. */
    private fun ask(text: String, photo: String? = null) {
        if (busy) return inbox.defer(listOf(Note(text)))
        if (store.state(model) != DownloadState.Ready) return download(text)
        if (prefs.getInt("wakeFails", 0) >= 3) {
            prefs.edit().putInt("wakeFails", 2).apply()
            return say("Free chat closed me a few times. Close other apps, then send that again.")
        }
        if (photo != null && prefs.getInt("photoStrikes", 0) >= 2) {
            return say(tr("I can't look right now. My eyes aren't working on this phone.", "지금은 볼 수가 없어. 이 폰에서는 눈이 잘 안 떠져."))
        }
        busy = true
        dropped = false
        if (journal.takeFresh()) free.forget()
        free.stay()
        // Something said at once, unless he has just said he is looking.
        if (call.active && photo == null) call.filler(languageOf(text) == "ko")
        publish()
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val prompt = call.note() + about.orEmpty() + text
            about = null
            var said = false
            try {
                val aloud: (suspend (String) -> Unit)? = if (!call.active) null else { part ->
                    val clean = honest(plain(part))
                    if (call.active && clean.isNotEmpty()) {
                        call.say(clean, after = true)
                        said = true
                    }
                }
                val (raw, spoken) = free.reply(prompt, photo, { dropped }, aloud)
                lastSpeed = "My last free chat answer took ${(System.currentTimeMillis() - started + 500) / 1000} seconds."
                if (dropped) return@launch
                val reply = honest(plain(raw)).ifEmpty { if (raw.isBlank()) "" else cannotDoThat(languageOf(text) == "ko") }
                if (reply.isEmpty()) say("Sorry, can you say that another way?")
                else {
                    journal.record(if (photo == null) text else "(showed the camera) $text", reply, LocalDateTime.now())
                    if (!call.active) say(reply)
                    else honest(plain(raw.substring(minOf(spoken, raw.length)))).let { rest ->
                        if (rest.isNotEmpty()) call.say(rest, after = true) else if (!said) call.say(reply)
                    }
                }
            } catch (e: Exception) {
                ensureActive()
                free.forget()
                if (!dropped) say("Free chat isn't working right now. Close other apps and try again.")
            } finally {
                busy = false
                // A picture from a call is not kept once he has seen it.
                photo?.let { File(it).delete() }
                setStatus("", -1)
                if (!call.active) free.unloadAfter(if (visible) IDLE else AWAY)
                inbox.poke()
                call.ready()
            }
        }
    }

    private fun download(text: String) {
        waiting = text
        if (downloader.running) return say("I'm still downloading. I'll answer when it's done.")
        setupChoice = "download" to "Download ${"%.1f".format(Locale.US, model.approxBytes / 1e9)} GB"
        say("For free chat I need to download my language model once. Everything else works without it.")
    }

    fun choose(id: String) {
        when (id) {
            "yes" -> answer(true)
            "no" -> answer(false)
            "snooze" -> call.snooze()
            "download" -> {
                setupChoice = null
                downloader.start()
            }
        }
        publish()
    }

    /** Jason's answer arrives a bubble at a time, like someone typing. */
    private fun say(text: String) {
        var quote = quoteNext
        quoteNext = null
        // On a call he is heard, not written.
        if (call.active) {
            call.say(text)
            return publish()
        }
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

    private fun notes(): String = chatNotes(manager, memory, journal, call.kind.value)

    fun publish() {
        val choices = JSONArray()
        fun add(id: String, label: String) = choices.put(JSONObject().put("id", id).put("label", label))
        if (pending.isNotEmpty() && !busy) {
            add("yes", tr("Yes", "네"))
            add("no", tr("No", "아니"))
        } else setupChoice?.let { add(it.first, it.second) }
        call.snoozeLabel?.let { add("snooze", it) }
        screen.value = JSONObject()
            .put("chat", chat.all()).put("typing", busy || composing > 0)
            .put("status", status).put("progress", progress)
            .put("choices", choices)
            .put("call", call.kind.value ?: false).put("muted", call.muted).put("since", call.since)
            .put("line", if (call.active) status.ifEmpty { call.line } else "").put("talk", call.speaking)
            .toString()
    }

    override fun onCleared() {
        Reach.onReply = null
        call.release()
        // Closing while it is writing would crash, and the process is going anyway.
        if (!busy) free.close()
    }
}
