package rw.itunda.jason

import android.app.ActivityManager
import android.app.Application
import java.io.ByteArrayOutputStream
import java.io.File
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.os.SystemClock
import android.util.Base64
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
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
    /** Set when Jason needs the camera; the screen takes the photo and calls [saw]. */
    val looking = MutableStateFlow<Quick.Look?>(null)
    private var seen = ""
    /** The question Jason raised himself, so that the answer teaches him when to speak up. */
    private var photo: String? = null

    private var bubble = ""
    private var heard = ""
    private var status = ""
    private var progress = -1
    private var story: JSONObject? = null
    private var talking = false
    private var busy = false
    private var testing = false
    private var loaded = false
    private var usingGpu = false
    private var modelName = ""
    private var modelId = ""
    private var light = true
    private var friendly = false
    private var roomy = false
    private var lastSpeed = "I haven't answered anything yet."
    private var lastPhoto = ""
    /** How the model was last loaded, needed to load it again with eyes. */
    private var loadedAs: Triple<String, Boolean, Int?>? = null
    private var lastChat = 0L
    private val pending = mutableListOf<Action>()
    private var setupChoice: Pair<String, String>? = null
    private var brainJob: Job? = null
    private val voice = Voice(app)

    private val journal = Journal(app)
    private val chat = ChatLog(app)
    /** The chat screen is open: everything stays silent and the microphone is ignored. */
    private var chatting = true
    /** The words being answered were typed, so the answer is written and not spoken. */
    private var quiet = true
    private var about: String? = null
    private var quoteNext: String? = null
    private var composing = 0
    private var writing: Job? = null
    private val inbox = Inbox(viewModelScope, ready = { !busy }, free = { pending.isEmpty() }) { read(it) }
    /** They came from a message notification, so the answer goes back the same way. */
    private var byMessage = false
    private var ringing: String? = null
    /** Set when the screen should step aside after a call. */
    val leave = MutableStateFlow(false)
    /** Calls into the page that are too frequent or brief to be part of the screen's state. */
    val acting = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var feel: JSONObject? = null
    private var felt: Pair<Feeling, Long>? = null
    private var briefing = false

    /** "audio" or "video" while on a call, otherwise null. */
    val call = MutableStateFlow<String?>(null)
    private var callStarted = 0L
    private var callMuted = false
    private var youCalled = false

    private var held = ""
    private var holding: Job? = null
    private var asked = ""
    private var thinkingSilently = false
    private var abandoned = false
    private var restarts = 0
    /** Only one thing at a time may touch the model's chat. */
    private val chatLock = Mutex()
    private var saying = ""
    private var echoUntil = 0L

    /** When you last finished a sentence, and how long he then took to start answering. */
    @Volatile private var spokeAt = 0L
    @Volatile private var replyDelay = 0L

    // Declared before init, which already talks and so reads this.
    private val hearing = Hearing(
        app, viewModelScope, store, prefs,
        object : Hearing.Screen {
            override val brainReady get() = loaded
            // On a call he keeps listening while he talks, so that you can cut in.
            override val deaf: Boolean get() = looking.value != null || callMuted
            override fun heard(text: String) = overheard(text)
            override fun attending(on: Boolean) {
                acting.tryEmit("attend($on)")
                attended(on)
            }
            override fun status(text: String, percent: Int) = setStatus(text, percent)
            override fun changed() = publish()
            override fun microphoneFailed() = say("I can't use the microphone right now.")
        },
    )

    init {
        // He got a new look and a voice to match; drop the voice picked for the old one, once.
        if (!prefs.getBoolean("catVoice", false)) prefs.edit().remove("voiceNumber").remove("pitch").putBoolean("catVoice", true).apply()
        ListenService.stopAsked = { viewModelScope.launch { endCall() } }
        Reach.onReply = { text -> viewModelScope.launch { replied(text) } }
        voice.onLevel = { acting.tryEmit("lip($it)") }
        voice.onLine = {
            if (it.isNotEmpty()) {
                saying = if (thinkingSilently) it else "$saying $it".takeLast(300)
                thinkingSilently = false
            } else echoUntil = SystemClock.elapsedRealtime() + 1200
            if (it.isNotEmpty() && spokeAt > 0) {
                replyDelay = SystemClock.elapsedRealtime() - spokeAt
                spokeAt = 0
            }
            acting.tryEmit("caption(${JSONObject.quote(it)})")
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
                if (getApplication<Application>().canReadCalendar()) "Thank you. Message me here, or call me with the buttons at the top."
                else "I can't see your calendar yet. You can allow it in Android Settings.",
            )
        }
        begin()
    }

    private fun begin() {
        if (brainJob == null) brainJob = viewModelScope.launch { getReady() }
        greetOncePerDay()
    }

    fun updateEars() = hearing.update()

    fun openChat(open: Boolean) {
        chatting = open
        quiet = open
        byMessage = false
        if (open) {
            voice.stop()
            story = null
        }
        publish()
    }

    /** Typed in the chat: shown at once, and answered in writing after a short pause. */
    fun text(words: String, quote: String = "", quoteMine: Boolean = false) {
        val note = Note(words, quote.ifBlank { null }, quoteMine)
        chat.add(mine = true, text = note.text, quote = note.quote, quoteMine = note.quoteMine)
        byMessage = false
        inbox.add(note)
        publish()
    }

    /** A picture picked in the chat. He waits a little, so a question can be typed to go with it. */
    fun photo(uri: Uri) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { savePhoto(getApplication(), uri) }
                ?: return@launch say("I couldn't open that picture.")
            chat.add(mine = true, text = "", photo = file.path)
            byMessage = false
            inbox.add(Note("", photo = file.path), pause = 3000)
            publish()
        }
    }

    /** They are choosing a photo, so his eyes can open meanwhile. */
    fun openEyesEarly() {
        if (!loaded || busy || llm.sees || chatLock.isLocked || prefs.getInt("photoStrikes", 0) >= 2) return
        viewModelScope.launch {
            chatLock.withLock {
                val (path, gpu, threads) = loadedAs ?: return@withLock
                // Left behind if opening them closes the app.
                prefs.edit().putBoolean("seeingNow", true).commit()
                try {
                    withContext(Dispatchers.IO) { llm.openEyes(notes(light), path, gpu, threads) }
                    lastChat = System.currentTimeMillis()
                } catch (e: Exception) {
                    ensureActive()
                    prefs.edit().putInt("photoStrikes", prefs.getInt("photoStrikes", 0) + 1).apply()
                } finally {
                    prefs.edit().remove("seeingNow").apply()
                }
            }
        }
    }

    fun typing() {
        warm()
        inbox.typing()
    }

    /** Gets the chat read and ready while they are still talking or typing. */
    private fun warm() {
        if (!loaded || busy || chatLock.isLocked) return
        if (System.currentTimeMillis() - lastChat <= 30 * 60_000) return
        viewModelScope.launch {
            chatLock.withLock {
                val ready = runCatching { withContext(Dispatchers.IO) { llm.newChat(notes(light)) } }.isSuccess
                if (ready) lastChat = System.currentTimeMillis()
            }
        }
    }

    private fun replied(words: String) {
        chat.add(mine = true, text = words)
        byMessage = true
        inbox.add(Note(words), pause = 0)
    }

    private fun actionable(text: String): Boolean {
        val word = text.trim().lowercase().trimEnd('.', '!', '?', '。', ',')
        return word in YES || word in NO || quick(text) != null || planIn(text, LocalDateTime.now()) != null || factIn(text) != null
    }

    /** Small talk is answered together. Requests are done one at a time, after it. */
    private fun read(notes: List<Note>) {
        val photo = notes.lastOrNull { it.photo != null }?.photo
        // Words sent with a picture are about the picture.
        val (requests, talk) = notes.partition { photo == null && actionable(it.text) }
        quiet = true
        if (photo != null) {
            val words = talk.map { it.text }.filter { it.isNotBlank() }.joinToString("\n")
            see(photo, words.ifBlank { if (chatsInKorean()) "이 사진 봐 봐." else "Look at this picture." })
        } else if (talk.isEmpty()) {
            inbox.defer(requests.drop(1))
            hear(requests.first().text, logged = true)
        } else {
            inbox.defer(requests)
            about = talk.lastOrNull { it.quote != null }?.let {
                "(This answers ${if (it.quoteMine) "their own earlier" else "your earlier"} message: \"${it.quote}\")\n"
            }
            quoteNext = pointOf(talk.map { it.text })
            hear(talk.joinToString("\n") { it.text }, logged = true)
        }
        inbox.poke()
    }

    private fun chatsInKorean(): Boolean {
        val log = chat.all()
        return (log.length() - 1 downTo 0).map { log.getJSONObject(it).getString("text") }
            .firstOrNull { it.isNotBlank() }?.let { languageOf(it) == "ko" } ?: true
    }

    /** Gemma looks at the picture itself. If that has crashed him before, he only names what is in it. */
    private fun see(photo: String, words: String) {
        if (!loaded) return say("I'm still getting ready. Send it again in a moment.")
        if (prefs.getInt("photoStrikes", 0) < 2) return ask(words, photo)
        viewModelScope.launch {
            val found = withContext(Dispatchers.Default) {
                runCatching { describe(lookAt(BitmapFactory.decodeFile(photo)), reading = false) }.getOrNull()
            }
            say(found ?: "I couldn't make sense of that picture.")
        }
    }

    /** Jason's written answer arrives a bubble at a time, like someone typing. */
    private fun write(text: String) {
        var quote = quoteNext
        quoteNext = null
        val parts = bubbles(text)
        // Away from the app they all arrive now, so the notification is complete.
        val away = byMessage && !hearing.visible
        composing++
        val before = writing
        writing = viewModelScope.launch {
            before?.join()
            parts.forEachIndexed { i, part ->
                if (i > 0 && !away) delay((400L + part.length * 35L).coerceAtMost(1800))
                chat.add(mine = false, text = part, quote = quote, quoteMine = true)
                quote = null
                publish()
            }
            composing--
            publish()
        }
        if (away) Reach.message(getApplication(), text, log = false)
    }

    fun ring(reason: String) {
        ringing = reason
        say("Jason is calling…", aloud = false, log = false)
    }

    fun answerCall(reason: String) {
        Reach.hush(getApplication())
        ringing = null
        connect(video = false, byYou = false)
        chatting = false
        quiet = false
        byMessage = false
        lastChat = 0
        journal.record("(a phone call)", reason, LocalDateTime.now())
        say("Hi, it's me. $reason", log = false)
    }

    /** You ring Jason. The microphone permission has been asked for by the screen. */
    fun startCall(video: Boolean) {
        if (call.value != null) return
        connect(video, byYou = true)
        chatting = false
        quiet = false
        byMessage = false
        story = null
        val korean = chat.all().let { log -> log.length() > 0 && languageOf(log.getJSONObject(log.length() - 1).getString("text")) == "ko" }
        say(
            when {
                !hearing.mayHear() -> "I can't hear you without the microphone."
                !hearing.ready -> "My ears are still getting ready. Give me a moment."
                korean -> "여보세요? 제이슨이에요."
                else -> "Hi, Jason here. What's up?"
            },
            log = false,
        )
    }

    private fun connect(video: Boolean, byYou: Boolean) {
        call.value = if (video) "video" else "audio"
        youCalled = byYou
        callMuted = false
        callStarted = System.currentTimeMillis()
        route(true)
        hearing.call(true)
        // A new chat, so that he knows he is on a call now.
        lastChat = 0
        if (video) openEyesEarly()
        warm()
    }

    /** Loudspeaker or earphones, through the path that cancels echo. */
    private fun route(on: Boolean) {
        voice.onCall(on)
        val audio = getApplication<Application>().getSystemService(AudioManager::class.java)
        runCatching {
            audio.mode = if (on) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            val earphones = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in EARPHONES }
            if (Build.VERSION.SDK_INT >= 31) {
                val speaker = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (on && !earphones && speaker != null) audio.setCommunicationDevice(speaker) else audio.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audio.isSpeakerphoneOn = on && !earphones
            }
        }
    }

    fun muteCall() {
        callMuted = !callMuted
        publish()
    }

    /** The button in a video call: have a look at what the camera shows now. */
    fun lookNow() {
        if (call.value == "video" && !busy) glance("지금 뭐가 보여?")
    }

    /** How they sounded when they said what is being answered now. */
    private var tone: String? = null
    private var callKorean = true

    /** Also read from the camera's thread. */
    val occupied: Boolean get() = busy || voice.speaking

    /** Read from the camera's thread. */
    val awaitingAnswer: Boolean get() = pending.isNotEmpty()

    /** The scanner saw something. He only remarks on it in a quiet moment. */
    fun noticed(notice: Notice) {
        // A nod or a shake answers the question he has just asked.
        if (notice == Notice.NOD || notice == Notice.SHAKE) {
            if (call.value == "video" && pending.isNotEmpty()) answer(notice == Notice.NOD)
            return
        }
        if (call.value != "video" || busy || voice.speaking || callMuted) return
        if (held.isNotEmpty() || pending.isNotEmpty() || asking != null || looking.value != null) return
        if (SystemClock.elapsedRealtime() - spokeAt < 4_000) return
        val words = remark(notice, callKorean)
        if (words != null) say(words, log = false)
        else if (prefs.getInt("photoStrikes", 0) < 2) glance(
            "(They said nothing. Something new is in front of the camera. In one short, natural sentence " +
                "${if (callKorean) "of casual Korean " else ""}react to what they seem to be showing you.)",
        )
    }

    /** What they asked while showing him something on a video call. */
    private var asking: String? = null

    /** Takes one picture from the call and answers [words] about it. */
    private fun glance(words: String) {
        asking = words
        looking.value = Quick.Look(reading = false, front = true)
    }

    private fun endCall() {
        Reach.hush(getApplication())
        ringing = null
        val kind = call.value
        call.value = null
        // And again once it is over.
        if (kind != null) lastChat = 0
        held = ""
        tone = null
        asking = null
        holding?.cancel()
        if (busy) abandon()
        voice.stop()
        if (kind != null) {
            route(false)
            hearing.call(false)
        }
        if (kind != null) {
            // Kept in the chat, the way a messaging app lists calls.
            val seconds = (System.currentTimeMillis() - callStarted) / 1000
            val name = if (kind == "video") "📹 영상통화" else "📞 음성통화"
            chat.add(mine = youCalled, text = "$name %d:%02d".format(seconds / 60, seconds % 60))
        }
        // Only a call that woke the phone puts Jason away again.
        leave.value = kind == null || !youCalled
        story = null
        bubble = ""
        chatting = true
        quiet = true
        publish()
    }

    fun onScreen(on: Boolean) {
        if (!on && call.value == null) voice.stop()
        hearing.onScreen(on)
        if (!on) return
        leave.value = false
        quiet = call.value == null
        byMessage = false
        val waiting = chat.waiting
        if (waiting != null && !busy) {
            chat.waiting = null
            text(waiting)
        } else if (!briefing && !busy && pending.isEmpty()) journal.takeDue(LocalDateTime.now())?.let(::followUp)
    }

    private fun followUp(question: String) {
        journal.record("(nothing yet)", question, LocalDateTime.now())
        lastChat = 0 // so the next chat knows what was just asked
        say(question)
    }

    /** Words from the microphone, which is only open during a call. */
    private fun overheard(text: String) {
        spokeAt = SystemClock.elapsedRealtime() - (END_SILENCE * 1000).toLong()
        if (call.value != null) {
            val word = text.trim().lowercase().trimEnd('.', '!', '?', '。', ',')
            if (word in HANG_UP) return endCall()
            val talking = voice.speaking
            if ((talking || SystemClock.elapsedRealtime() < echoUntil) && isEcho(text, saying)) return voice.soften(false)
            // "응" while he talks means carry on, unless he is waiting for a yes or no.
            if (talking && isNod(text) && pending.isEmpty()) return voice.soften(false)
            if (talking) {
                voice.stop()
                voice.soften(false)
                about = "(They cut in while you were saying: \"${saying.take(120)}\". Listen to what they say now.)\n"
                if (isStop(text)) {
                    if (busy) abandon()
                    return
                }
            }
            return turn(text)
        }
    }

    /** What they have said so far this turn. Waits longer if the sentence sounds unfinished. */
    private fun turn(words: String) {
        // A nod while he is thinking is not something new to think about.
        if (busy && isNod(words) && pending.isEmpty()) return
        if (held.isEmpty()) tone = null
        hearing.tone?.let { tone = it }
        callKorean = languageOf(words) == "ko"
        held = "$held $words".trim()
        holding?.cancel()
        if (unfinished(held)) hold(2200) else reply()
    }

    private fun hold(millis: Long) {
        holding = viewModelScope.launch {
            delay(millis)
            reply()
        }
    }

    private fun reply() {
        val words = held
        if (words.isEmpty()) return
        if (busy) {
            // They added something before he started answering: think again, with all of it. Only
            // once, or a noisy room would keep him from ever answering. Otherwise it waits its turn.
            if (thinkingSilently && !abandoned && restarts == 0 && words.count { it.isLetterOrDigit() } >= 4) {
                restarts++
                held = if (asked.startsWith("(")) words else "$asked $words"
                abandon()
            }
            return
        }
        held = ""
        quiet = false
        byMessage = false
        hear(words)
    }

    private fun abandon() {
        abandoned = true
        voice.stop()
        llm.stop()
    }

    /** Someone started or stopped making speech sounds. */
    private fun attended(on: Boolean) {
        viewModelScope.launch {
            if (on) {
                holding?.cancel()
                warm()
                // Trail off, as people do, while finding out whether they are cutting in.
                if (call.value != null && voice.speaking) voice.soften(true)
            } else {
                delay(900)
                voice.soften(false)
                if (held.isNotEmpty() && holding?.isActive != true) hold(600)
            }
        }
    }

    fun saw(picture: Bitmap?, request: Quick.Look) {
        looking.value = null
        val words = asking
        asking = null
        if (picture == null) return say("I couldn't use the camera.")
        if (words != null) {
            // The call may have ended while the picture was being taken.
            if (call.value != "video") return
            val frame = File(getApplication<Application>().cacheDir, "look.jpg")
            val scale = minOf(1f, 768f / maxOf(picture.width, picture.height))
            val small = Bitmap.createScaledBitmap(picture, (picture.width * scale).toInt(), (picture.height * scale).toInt(), true)
            frame.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            return see(frame.path, words)
        }
        viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.Default) { lookAt(picture) }
                val words = describe(found, request.reading)
                seen = words.take(300)
                lastChat = 0 // so the next chat knows what was just seen
                val small = Bitmap.createScaledBitmap(picture, 480, maxOf(1, 480 * picture.height / picture.width), true)
                val jpeg = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                photo = "data:image/jpeg;base64," + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP)
                bubble = ""
                showStory("👁️", "I see", words)
            } catch (e: Exception) {
                say("I couldn't make sense of that picture.")
            }
        }
    }

    private fun greetOncePerDay() {
        val today = LocalDate.now().toString()
        if (!getApplication<Application>().canReadCalendar() || prefs.getString("greeted", "") == today) return
        prefs.edit().putString("greeted", today).apply()
        showBrief(tomorrow = LocalTime.now().hour >= 20)
    }

    private fun showBrief(tomorrow: Boolean) {
        briefing = true
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { if (tomorrow) manager.evening() else manager.briefing() }
            val title = if (tomorrow) "Tomorrow" else "Your day"
            val question = journal.takeDue(LocalDateTime.now())
            if (question != null) {
                journal.record("(nothing yet)", question, LocalDateTime.now())
                lastChat = 0
            }
            val words = listOfNotNull(text, question).joinToString("\n")
            say(if (call.value == null) "$title\n$words" else "$title. $words", aloud = call.value != null)
            briefing = false
        }
    }

    fun showStory(icon: String, title: String, text: String) {
        if (chatting || quiet) {
            // In the chat, or by message, it is written there instead of shown full screen and read out.
            photo = null
            return say("$title\n$text", aloud = false)
        }
        story = JSONObject().put("icon", icon).put("title", title).put("text", text).put("photo", photo ?: "")
        photo = null
        publish()
        speak("$title. $text")
    }

    /** Picks a model that suits the phone, downloads it and loads it. Nothing for the user to choose. */
    private suspend fun getReady() {
        val memoryInfo = ActivityManager.MemoryInfo()
        getApplication<Application>().getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        val normal = MODELS.first { it.id == NORMAL }
        roomy = memoryInfo.totalMem > 7_000_000_000L
        store.deleteRetired()
        var model = if (prefs.getBoolean("biggest", false)) MODELS.first { it.id == BIGGEST } else normal
        // A "gpuTrying" mark left behind means the app died while using the graphics chip.
        if (prefs.getBoolean("gpuTrying", false)) {
            prefs.edit().putInt("gpuStrikes", prefs.getInt("gpuStrikes", 0) + 1).remove("gpuTrying").apply()
        }
        if (prefs.getBoolean("seeingNow", false)) {
            prefs.edit().putInt("photoStrikes", prefs.getInt("photoStrikes", 0) + 1).remove("seeingNow").apply()
        }
        // A "loading" mark left behind means the app died while loading that model.
        if (prefs.getString("loading", null) == model.id) {
            prefs.edit().putInt("fails-${model.id}", prefs.getInt("fails-${model.id}", 0) + 1).remove("loading").apply()
        }
        if (model != normal && prefs.getInt("fails-${model.id}", 0) >= 2) {
            store.delete(model)
            prefs.edit().remove("biggest").apply()
            model = normal
            say("That brain didn't fit on this phone, so I'm using my usual one.")
        }
        while (!loaded) {
            when (val state = withContext(Dispatchers.IO) { store.state(model) }) {
                DownloadState.Missing -> {
                    val problem = store.start(model)
                    if (problem != null) return setStatus(problem, -1)
                }
                is DownloadState.Running -> {
                    val percent = (state.done * 100 / state.total).toInt().coerceIn(0, 100)
                    setupChoice = null
                    setStatus(
                        if (state.waiting) "Waiting for the internet ($percent%)." else "Getting my brain ready… $percent%",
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
                    try {
                        wake(model)
                        setStatus("", -1)
                    } catch (e: Exception) {
                        if (model == normal) return setStatus("I couldn't wake up. Close me and open me again. (${e.message})", -1)
                        store.delete(model)
                        prefs.edit().remove("biggest").apply()
                        model = normal
                    }
                }
            }
            delay(1000)
        }
    }

    /** Loads the model the fastest way for this phone. The first time, it tries several and compares. */
    private suspend fun wake(model: Model) {
        val path = store.file(model).path
        // Without much memory, even the big brain gets the short prompt and no tools.
        // Without much memory: a short prompt and no tools.
        val small = !roomy
        light = small
        friendly = small
        val notes = withContext(Dispatchers.IO) { notes(small) }
        var loadedOn: String? = null
        // "on" is "gpu", or "cpu" followed by the number of cores to use.
        suspend fun load(on: String) {
            val gpu = on == "gpu"
            if (gpu) prefs.edit().putBoolean("gpuTrying", true).commit() else prefs.edit().putString("loading", model.id).commit()
            try {
                withContext(Dispatchers.IO) { llm.load(path, gpu, notes, small, on.removePrefix("cpu").toIntOrNull()) }
                loadedOn = on
                loadedAs = Triple(path, gpu, on.removePrefix("cpu").toIntOrNull())
            } finally {
                prefs.edit().remove(if (gpu) "gpuTrying" else "loading").apply()
            }
        }
        val gpuAllowed = prefs.getInt("gpuStrikes", 0) < 2
        var choice = prefs.getString("best-${model.id}", null)
        if (choice == null) {
            // A big model on a phone short of memory is loaded once, on the processor, not three times over.
            val options = if (!roomy) listOf("cpu4")
            else listOf("cpu2", "cpu4") + if (gpuAllowed) listOf("gpu") else emptyList()
            val speeds = mutableMapOf<String, Double>()
            testing = true
            options.forEachIndexed { i, on ->
                setStatus("Finding the fastest way to run (${i + 1} of ${options.size}). Only this once…", -1)
                try {
                    load(on)
                    if (on == "gpu") prefs.edit().putBoolean("gpuTrying", true).commit()
                    speeds[on] = withContext(Dispatchers.IO) { llm.measure() }
                } catch (e: Exception) {
                    if (on == "gpu") prefs.edit().putInt("gpuStrikes", 2).apply()
                } finally {
                    if (on == "gpu") prefs.edit().remove("gpuTrying").apply()
                }
            }
            testing = false
            choice = speeds.maxByOrNull { it.value }?.key ?: "cpu4"
            val report = speeds.entries.joinToString("\n") { "${label(it.key)}: ${"%.1f".format(Locale.US, it.value)} letters a second" }
            prefs.edit().putString("best-${model.id}", choice).putString("test-${model.id}", report).apply()
        }
        if (choice == "gpu" && prefs.getInt("gpuStrikes", 0) >= 2) choice = "cpu4"
        if (loadedOn != choice) {
            try {
                load(choice)
            } catch (e: Exception) {
                if (choice != "gpu") throw e
                prefs.edit().putInt("gpuStrikes", 2).apply()
                load("cpu4")
            }
        }
        prefs.edit().remove("fails-${model.id}").apply()
        usingGpu = loadedOn == "gpu"
        modelName = model.title
        modelId = model.id
        loaded = true
        lastChat = System.currentTimeMillis()
        updateEars()
    }

    private fun label(on: String) = if (on == "gpu") "Graphics chip" else "${on.removePrefix("cpu")} processor cores"

    /** Everything needed to work out why it is slow, on one card to screenshot. */
    private fun speedReport() {
        val app = getApplication<Application>()
        val memoryInfo = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        fun gb(bytes: Long) = "%.1f".format(Locale.US, bytes / 1e9)
        val saving = app.getSystemService(PowerManager::class.java).isPowerSaveMode
        val text = listOf(
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
            "Memory: ${gb(memoryInfo.availMem)} GB free of ${gb(memoryInfo.totalMem)} GB",
            "Battery saver: ${if (saving) "ON (this slows me down)" else "off"}",
            if (loaded) "Now: $modelName, ${if (usingGpu) "graphics chip" else "processor"}" else "Still getting ready.",
            lastSpeed,
            lastPhoto,
            if (replyDelay == 0L) "" else
                "Out loud: I started answering ${replyDelay / 100 / 10.0} s after you stopped. Writing down your words took ${hearing.decodeMillis / 100 / 10.0} s.",
            voice.lastTiming,
            if (hearing.tags.isEmpty()) "" else "Your voice last sounded: ${hearing.tags}",
            prefs.getString("test-$modelId", "").orEmpty(),
        ).joinToString("\n")
        story = JSONObject().put("icon", "⏱️").put("title", "Speed check").put("text", text)
        bubble = ""
        publish()
    }

    /** Starts over with another model or processor. */
    private fun reload() {
        brainJob?.cancel()
        loaded = false
        brainJob = viewModelScope.launch {
            withContext(Dispatchers.IO) { llm.close() }
            getReady()
        }
    }

    fun choose(id: String) {
        when (id) {
            "pickup" -> return ringing?.let { answerCall(it) } ?: Unit
            "decline", "hangup" -> return endCall()
        }
        val parts = id.split(":")
        val model = MODELS.firstOrNull { it.id == parts.getOrNull(1) }
        when (parts[0]) {
            "yes" -> answer(true)
            "no" -> answer(false)
            "retry" -> model?.let { store.start(it) }
        }
        setupChoice = null
        publish()
    }

    private fun answer(yes: Boolean) {
        val action = pending.firstOrNull() ?: return
        // Android will not let an app open the clock from the background.
        if (yes && !hearing.visible && (action is Action.Timer || action is Action.Alarm)) {
            say("Open me and tap Yes, and I'll set it.")
            Reach.message(getApplication(), action.question)
            return
        }
        pending.removeFirst()
        if (yes) {
            val result = tools.perform(action)
            viewModelScope.launch(Dispatchers.IO) { manager.run() }
            lastChat = 0 // the schedule changed, so the next chat reads it again
            say(result)
        } else say("Okay, I won't.")
        inbox.poke()
    }

    fun hear(text: String, logged: Boolean = false) {
        if (busy) return
        heard = text
        story = null
        if (quiet && !logged) chat.add(mine = true, text = text)
        journal.notice(text, LocalDateTime.now())
        react(text)
        val word = text.trim().lowercase().trimEnd('.', '!', '?', '。', ',')
        if (pending.isNotEmpty() && word in YES) return answer(true)
        if (pending.isNotEmpty() && word in NO) return answer(false)
        pending.clear()
        val request = quick(text)
        val showing = call.value == "video" && prefs.getInt("photoStrikes", 0) < 2 &&
            if (request is Quick.Look) !request.reading else request == null && wantsEyes(text)
        if (showing) return glance(text)
        when (request) {
            is Quick.Timer -> offer(Action.Timer(request.seconds, ""))
            is Quick.Alarm -> offer(Action.Alarm(request.hour, request.minute, ""))
            Quick.Today -> showBrief(tomorrow = false)
            Quick.Tomorrow -> showBrief(tomorrow = true)
            Quick.Speed -> speedReport()
            Quick.NormalBrain, Quick.BiggestBrain -> {
                prefs.edit().putBoolean("biggest", request == Quick.BiggestBrain).remove("fails-$BIGGEST").apply()
                say("Okay, give me a moment to switch.")
                reload()
            }
            Quick.GraphicsOff -> {
                prefs.edit().putInt("gpuStrikes", 2).apply()
                say("Okay, I'll stop using the graphics chip.")
                reload()
            }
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
            is Quick.Voice -> {
                prefs.edit().putBoolean("voice", request.on).apply()
                if (!request.on) voice.stop()
                say(if (request.on) "Okay, I'll talk." else "Okay, I'll be quiet.")
            }
            is Quick.ChangeVoice -> {
                val current = prefs.getInt("voiceNumber", DEFAULT_VOICE)
                val next = request.number?.let { (it - 1).coerceIn(0, VOICES - 1) } ?: ((current + 1) % VOICES)
                prefs.edit().putInt("voiceNumber", next).putBoolean("voice", true).apply()
                say("Hi, I'm Jason! This is voice ${next + 1}. 안녕하세요, 저는 제이슨이에요.")
            }
            is Quick.Pitch -> {
                val pitch = (prefs.getFloat("pitch", DEFAULT_PITCH) + if (request.higher) 0.1f else -0.1f).coerceIn(0.85f, 1.55f)
                prefs.edit().putFloat("pitch", pitch).putBoolean("voice", true).apply()
                say("How about this? 이 목소리는 어때요?")
            }
            Quick.Learned -> say(
                memory.facts.takeLast(8).joinToString("\n").ifEmpty { "Nothing yet. Tell me what you like, and I'll remember." },
            )
            is Quick.CallMe -> {
                val now = LocalDateTime.now()
                val time = request.at?.let { at -> now.toLocalDate().atTime(at).let { if (it > now) it else it.plusDays(1) } }
                    ?: now.plusSeconds(request.seconds!!.toLong())
                if (!manager.canNotify()) say("Allow my notifications in Android Settings, so I can call you.")
                else {
                    manager.callAt(time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    say(if (request.at == null) "Okay, I'll call you soon." else "Okay, I'll call you at ${time.format(CLOCK_FORMAT)}.")
                }
            }
            is Quick.CallBefore -> {
                manager.callBefore = request.on
                if (!request.on) manager.cancelCalls()
                say(if (request.on) "Okay, I'll call you before things on your calendar." else "Okay, no more calls.")
            }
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
            is Quick.Look -> if (!hearing.visible) say("Open me first, so I can look.") else {
                say(if (request.reading) "Let me read it." else "Let me look.")
                looking.value = request
            }
            is Quick.Reminders -> {
                manager.enabled = request.on
                say(if (request.on) "Reminders are on." else "Reminders are off.")
            }
            null -> understand(text)
        }
    }

    /** Plans and facts are picked up by plain code; everything else is a chat. */
    private fun understand(text: String) {
        val plan = planIn(text, LocalDateTime.now())
        val fact = if (plan == null) factIn(text) else null
        when {
            plan != null -> offer(Action.Event(plan.title, plan.start, 60))
            fact != null -> {
                memory.remember(fact)
                changed(if (fact.any { it in '가'..'힣' }) "알겠어요. 기억할게요." else "Got it. I'll remember that.")
            }
            loaded -> ask(text)
            else -> say("I'm still getting ready. For now I can do timers, alarms, today and tomorrow.")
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

    private fun changed(reply: String) {
        lastChat = 0 // the notes changed, so the next chat reads them again
        say(reply)
    }

    private fun offer(action: Action) {
        pending += action
        say(action.question)
    }

    private fun ask(text: String, photo: String? = null) {
        busy = true
        abandoned = false
        asked = text
        thinkingSilently = true
        saying = ""
        bubble = "Let me see…"
        publish()
        viewModelScope.launch {
            val raw = StringBuilder()
            var spoken = 0
            var firstWord = 0L
            val started = System.currentTimeMillis()
            val prompt = about.orEmpty() + tone?.let(::toneNote).orEmpty() + text
            about = null
            tone = null
            // What the scanner asks of him is not something they said.
            val unprompted = text.startsWith("(")
            // Out loud, he makes a small sound at once instead of leaving silence.
            // Looking on a call takes seconds, so he says what he is doing.
            val lookingNow = photo != null && call.value != null
            if (lookingNow) {
                val korean = if (unprompted) callKorean else languageOf(text) == "ko"
                speak(
                    if (unprompted) { if (korean) "어, 잠깐." else "Oh, hang on." }
                    else if (korean) "잠깐만, 볼게." else "Hang on, let me see.",
                    after = false,
                )
            }
            val filled = lookingNow || !quiet && !chatting && (call.value != null || prefs.getBoolean("voice", true)) &&
                voice.think(languageOf(text) == "ko")
            var sentAt = started
            var writingSeen = ""
            suspend fun stream() = llm.send(withWriting(prompt, writingSeen), photo).collect { piece ->
                raw.append(piece)
                withContext(Dispatchers.Main) {
                    if (abandoned) return@withContext
                    val shown = honest(plain(raw.toString()))
                    if (shown.isNotEmpty() && firstWord == 0L) firstWord = System.currentTimeMillis()
                    bubble = shown.ifEmpty { "Let me see…" }
                    publish()
                    // Read each sentence as soon as it is complete instead of waiting for the end.
                    val end = speakableEnd(shown, spoken)
                    if (end > spoken) {
                        if (spoken == 0) react(shown.substring(0, end))
                        speak(shown.substring(spoken, end), after = spoken > 0 || filled)
                        spoken = end
                    }
                }
            }
            val unproven = usingGpu && !prefs.getBoolean("gpuProven", false)
            if (unproven) prefs.edit().putBoolean("gpuTrying", true).commit()
            try {
                chatLock.withLock { withContext(Dispatchers.IO) {
                    // A fresh chat now and then keeps the time and schedule current.
                    if (System.currentTimeMillis() - lastChat > 30 * 60_000) llm.newChat(notes(light))
                    // Stopped while getting ready: do not write an answer nobody wants.
                    if (abandoned) return@withContext
                    if (photo != null) {
                        // Left behind if looking closes the app.
                        prefs.edit().putBoolean("seeingNow", true).commit()
                        if (!llm.sees) {
                            withContext(Dispatchers.Main) { setStatus("Opening my eyes…", -1) }
                            val (path, gpu, threads) = loadedAs!!
                            llm.openEyes(notes(light), path, gpu, threads)
                        } else if (llm.holdsPicture) llm.newChat(notes(light))
                        withContext(Dispatchers.Main) { setStatus("Looking…", -1) }
                        sentAt = System.currentTimeMillis()
                        writingSeen = runCatching { readText(BitmapFactory.decodeFile(photo)) }.getOrDefault("")
                    }
                    try {
                        stream()
                    } catch (e: Exception) {
                        ensureActive()
                        if (abandoned || raw.isNotEmpty()) throw e
                        // The chat grew too long, or was left stopped. Start over and ask once more.
                        llm.newChat(notes(light))
                        stream()
                    }
                } }
                // A stopped answer stays half-written in the chat, so the next one starts fresh.
                lastChat = if (abandoned) 0 else System.currentTimeMillis()
                if (abandoned) return@launch
                if (unproven) prefs.edit().putBoolean("gpuProven", true).apply()
                if (photo != null) {
                    prefs.edit().remove("photoStrikes").apply()
                    lastPhoto = "Last photo: ${seconds(sentAt - started)} to open my eyes, then started answering after " +
                        "${seconds(firstWord - sentAt)} and finished after ${seconds(lastChat - sentAt)}."
                }
                lastSpeed = "My last answer started after ${seconds(firstWord - started)} and finished after ${seconds(lastChat - started)}."
                val question = pending.firstOrNull()?.question
                val reply = honest(plain(raw.toString())).ifEmpty {
                    if (raw.isBlank()) "" else cannotDoThat(languageOf(text) == "ko")
                }
                if (reply.isNotEmpty()) journal.record(if (photo == null) text else if (unprompted) "(showed something on the video call)" else if (lookingNow) "(showed the camera) $text" else "(sent a photo) $text", reply, LocalDateTime.now())
                when {
                    question != null -> say(question)
                    reply.isEmpty() -> say("Sorry, can you say that another way?")
                    else -> {
                        if (reply.length > spoken) speak(reply.substring(spoken), after = spoken > 0 || filled)
                        say(reply, aloud = false)
                    }
                }
            } catch (e: CancellationException) {
                ensureActive()
                lastChat = 0
                val partly = honest(plain(raw.toString()))
                if (!abandoned) {
                    if (partly.isEmpty()) say("Sorry, can you say that again?") else say(partly, aloud = false)
                }
            } catch (e: Exception) {
                lastChat = 0
                if (abandoned) return@launch
                if (photo != null) {
                    prefs.edit().putInt("photoStrikes", prefs.getInt("photoStrikes", 0) + 1).apply()
                    say("I couldn't look at that picture.")
                } else if (unproven) {
                    prefs.edit().putInt("gpuStrikes", 2).apply()
                    say("The graphics chip didn't work, so I'm switching. Please ask me again in a moment.")
                    reload()
                } else say("Sorry, something went wrong. Please ask me again.")
            } finally {
                if (unproven) prefs.edit().remove("gpuTrying").apply()
                if (photo != null) {
                    prefs.edit().remove("seeingNow").apply()
                    // A frame from a call is not kept once he has seen it.
                    if (photo.endsWith("look.jpg")) File(photo).delete()
                    setStatus("", -1)
                }
                busy = false
                thinkingSilently = false
                publish()
                inbox.poke()
                if (!abandoned) restarts = 0
                // What they said meanwhile.
                if (held.isNotEmpty() && holding?.isActive != true) reply()
            }
        }
    }

    fun tap() {
        voice.stop()
        if (busy) abandon()
        story = null
        publish()
    }

    private fun seconds(millis: Long) = "${(millis.coerceAtLeast(0) + 500) / 1000} seconds"

    /** Shows on his face that he took in these words, without repeating the same act. */
    private fun react(text: String) {
        val feeling = feelingOf(text) ?: return
        val at = SystemClock.elapsedRealtime()
        if (felt?.let { it.first == feeling && at - it.second < 15_000 } == true) return
        felt = feeling to at
        feel = JSONObject().put("id", at).put("pose", feeling.pose).put("emoji", feeling.emoji)
    }

    fun say(text: String, aloud: Boolean = true, log: Boolean = true) {
        react(text)
        if (log && quiet) write(text)
        else if (byMessage && !hearing.visible && log) Reach.message(getApplication(), text, log = false)
        bubble = text
        story = null
        talking = true
        publish()
        if (aloud) speak(text)
        viewModelScope.launch {
            delay((text.length * 60L).coerceIn(1000, 8000))
            talking = false
            publish()
        }
    }

    private fun speak(text: String, after: Boolean = false) {
        if ((prefs.getBoolean("voice", true) || call.value != null) && !quiet && !chatting) voice.speak(text, after)
    }

    private fun setStatus(text: String, percent: Int) {
        status = text
        progress = percent
        publish()
    }

    private fun notes(brief: Boolean): String {
        val events = manager.upcoming().take(if (brief) 3 else 10)
        val tasks = memory.tasks.take(if (brief) 3 else 15)
        val facts = memory.facts.takeLast(if (brief) 3 else 15)
        return scene(call.value) + (if (seen.isEmpty()) "" else "Your camera just showed: $seen\n") + "Upcoming events:\n" + events.joinToString("\n") { "${it.start.toLocalDate()} ${it.line()}" }.ifEmpty { "none" } +
            "\nOpen to-dos:\n" + tasks.joinToString("\n").ifEmpty { "none" } +
            "\nAbout the user:\n" + facts.joinToString("\n").ifEmpty { "nothing yet" } +
            if (friendly) "\nEarlier talk:\n" + journal.recent(LocalDateTime.now()).ifEmpty { "none" } else ""
    }

    fun publish() {
        val choices = JSONArray()
        fun add(id: String, label: String) = choices.put(JSONObject().put("id", id).put("label", label))
        if (ringing != null) {
            add("pickup", "📞 Answer")
            add("decline", "Decline")
        } else if (pending.isNotEmpty() && !busy) {
            add("yes", "Yes")
            add("no", "No")
        } else setupChoice?.let { add(it.first, it.second) }
        val (mode, expr) = when {
            busy -> "Stand" to "Thinking"
            pending.isNotEmpty() -> "Wave" to "Smile"
            else -> "Stand" to "Auto"
        }
        screen.value = JSONObject()
            .put("mode", mode).put("expr", expr).put("talk", talking)
            .put("bubble", bubble).put("heard", heard).put("status", if (ringing != null) "Jason is calling…" else status).put("progress", progress)
            .put("busy", busy || testing).put("choices", choices).put("story", story ?: JSONObject.NULL)
            .put("feel", feel ?: JSONObject.NULL)
            .put("chat", chat.all()).put("call", call.value ?: false).put("muted", callMuted).put("since", callStarted).put("typing", quiet).put("composing", composing > 0)
            // On a call he is only heard. Words show if his voice is off, or there's a button to answer.
            .put("words", (!prefs.getBoolean("voice", true) && call.value == null) || choices.length() > 0)
            .toString()
    }

    override fun onCleared() {
        Reach.onReply = null
        hearing.release()
        voice.shutdown()
        if (!busy) llm.close()
    }

    private companion object {
        const val VOICES = 10
        const val NORMAL = "gemma4-e2b"
        const val BIGGEST = "gemma4-e4b"
        val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        val EARPHONES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        val HANG_UP = setOf("hang up", "bye bye", "end the call", "끊어", "끊어요", "이제 끊을게", "끊을게")
        val YES = setOf("yes", "yes please", "네 좋아요", "네네", "yeah", "yep", "ok", "okay", "sure", "do it", "네", "응", "좋아")
        val NO = setOf("no", "nope", "cancel", "don't", "아니", "아니요", "취소")
    }
}
