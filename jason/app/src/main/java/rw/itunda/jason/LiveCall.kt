package rw.itunda.jason

import android.app.Application
import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HANG_UP = setOf("hang up", "bye bye", "end the call", "끊어", "끊어요", "이제 끊을게", "끊을게")
/** Quiet on both sides, in milliseconds, before he says something himself. Once a call. */
private const val LULL = 30_000L

private val EARPHONES = setOf(
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
)

/**
 * A voice or video call: the microphone, the voice, taking turns and what the camera notices.
 * What to answer is up to [brain]. All of it is let go when the call ends.
 */
class LiveCall(
    private val app: Application,
    private val scope: CoroutineScope,
    store: ModelStore,
    private val prefs: SharedPreferences,
    private val brain: Talk,
) {
    interface Talk {
        val busy: Boolean
        /** True while he has asked a yes or no question. */
        val waitingForAnswer: Boolean
        val korean: Boolean
        fun hear(words: String)
        fun confirm(yes: Boolean)
        /** Stop writing the reply he is on. */
        fun abandon()
        fun look(photo: String, words: String)
        fun changed()
        fun started(video: Boolean)
        fun ended(video: Boolean, seconds: Long)
    }

    /** "audio" or "video" while on a call, otherwise null. */
    val kind = MutableStateFlow<String?>(null)
    val active: Boolean get() = kind.value != null
    /** True when the screen should take one picture and hand it to [saw]. */
    val wantsPicture = MutableStateFlow(false)
    var muted = false
        private set
    var since = 0L
        private set
    /** How long the last answer took to start, for the speed check. */
    var timing = ""
        private set
    private var status = ""

    private var speaker: Speaker? = null
    val speaking: Boolean get() = speaker?.speaking == true
    private var saying = ""
    private var echoUntil = 0L
    private var stoppedAt = 0L

    private var held = ""
    private var holding: Job? = null
    private var tone: String? = null
    private var cutIn = ""
    private var lastKorean = true
    private var asking: String? = null

    private val hearing = Hearing(
        app, scope, store, prefs,
        object : Hearing.Screen {
            // He keeps listening while he talks, so that you can cut in.
            override val deaf: Boolean get() = muted || wantsPicture.value
            override fun heard(text: String) = overheard(text)
            override fun attending(on: Boolean) {
                scope.launch { attended(on) }
            }
            override fun status(text: String, percent: Int) {
                status = if (percent >= 0 && text.isNotEmpty() && '%' !in text) "$text $percent%" else text
                brain.changed()
            }
            override fun changed() = brain.changed()
            override fun microphoneFailed() = status("마이크를 쓸 수 없어. I can't use the microphone.", -1)
        },
    )

    /** The line under his name. */
    val line: String
        get() = when {
            status.isNotEmpty() -> status
            muted -> "마이크 꺼짐 · Muted"
            brain.busy -> "생각 중… · Thinking"
            speaking -> ""
            hearing.listening -> "듣고 있어 · Listening"
            else -> "연결 중… · Connecting"
        }

    private var lastSound = 0L
    private var manners: Job? = null
    private var leaving = false

    /** He picks up like a person, and speaks up once if it goes quiet. */
    private fun mind(greet: Boolean) {
        manners = scope.launch {
            val manager = Manager(app)
            if (greet) {
                val events = withContext(Dispatchers.IO) { manager.upcoming() }
                if (rang == null && held.isEmpty() && !brain.busy) {
                    val hello = greetingText(LocalDateTime.now(), events, brain.korean)
                    say(hello)
                    cutIn = "(You picked up saying: \"$hello\")\n"
                }
            }
            lastSound = SystemClock.elapsedRealtime()
            while (true) {
                delay(3_000)
                if (brain.busy || speaking || muted || held.isNotEmpty() || brain.waitingForAnswer || !hearing.listening) {
                    lastSound = SystemClock.elapsedRealtime()
                } else if (SystemClock.elapsedRealtime() - lastSound > LULL) {
                    val events = withContext(Dispatchers.IO) { manager.upcoming() }
                    val words = lullText(LocalDateTime.now(), events, Memory(app).tasks, brain.korean)
                    say(words)
                    cutIn = "(It was quiet, so you said: \"$words\")\n"
                    return@launch
                }
            }
        }
    }

    /** Says goodbye before the line drops. */
    private fun leave() {
        leaving = true
        brain.abandon()
        say(goodbyeText(LocalDateTime.now(), lastKorean))
        scope.launch {
            delay(600)
            for (i in 1..30) if (speaking) delay(150)
            end()
        }
    }

    fun start(video: Boolean, greet: Boolean = true) {
        if (active) return
        if (!hearing.mayHear()) return
        ListenService.stopAsked = { scope.launch { end() } }
        muted = false
        since = System.currentTimeMillis()
        status = ""
        speaker = Speaker(app, forCall = true).also {
            it.quiet = {
                echoUntil = SystemClock.elapsedRealtime() + 700
                scope.launch { brain.changed() }
            }
        }
        kind.value = if (video) "video" else "audio"
        route(true)
        hearing.call(true)
        brain.started(video)
        leaving = false
        lastKorean = brain.korean
        mind(greet)
    }

    /** Set when this call is one he rang them for. */
    private var rang: Ringing? = null
    private var volumeBefore: Int? = null
    val snoozeLabel: String? get() = rang?.let { if (it.korean) "5분 뒤 다시" else "Again in 5 min" }

    /** They picked up his call: he says why he rang, and then it is an ordinary call. */
    fun answer(ringing: Ringing) {
        start(video = false, greet = false)
        if (!active) return
        rang = ringing
        loudEnough()
        Journal(app).record("(you phoned them)", ringing.words, LocalDateTime.now())
        say(ringing.words)
    }

    fun snooze() {
        val ringing = rang ?: return
        Calls(app).book(LocalDateTime.now().plusMinutes(5), ringing.about, ringing.korean)
        end()
    }

    /** A wake-up must not be lost to a call volume left low. It is put back afterwards. */
    private fun loudEnough() {
        val audio = app.getSystemService(AudioManager::class.java)
        runCatching {
            val wanted = audio.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL) * 4 / 5
            val now = audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            if (now < wanted) {
                audio.setStreamVolume(AudioManager.STREAM_VOICE_CALL, wanted, 0)
                volumeBefore = now
            }
        }
    }

    fun end() {
        val was = kind.value ?: return
        kind.value = null
        manners?.cancel()
        holding?.cancel()
        held = ""
        tone = null
        cutIn = ""
        asking = null
        wantsPicture.value = false
        brain.abandon()
        rang = null
        volumeBefore?.let {
            runCatching { app.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_VOICE_CALL, it, 0) }
        }
        volumeBefore = null
        hearing.call(false)
        speaker?.shutdown()
        speaker = null
        route(false)
        brain.ended(was == "video", (System.currentTimeMillis() - since) / 1000)
    }

    fun release() {
        hearing.release()
        speaker?.shutdown()
    }

    fun onScreen(on: Boolean) = hearing.onScreen(on)

    private fun route(on: Boolean) {
        val audio = app.getSystemService(AudioManager::class.java)
        runCatching {
            audio.mode = if (on) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            val earphones = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in EARPHONES }
            if (Build.VERSION.SDK_INT >= 31) {
                val loud = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (on && !earphones && loud != null) audio.setCommunicationDevice(loud) else audio.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audio.isSpeakerphoneOn = on && !earphones
            }
        }
    }

    fun mute() {
        muted = !muted
        brain.changed()
    }

    /** Says something, or with [after] adds it to what he is already saying. */
    fun say(text: String, after: Boolean = false) {
        saying = if (after) "$saying $text" else text
        if (stoppedAt > 0) {
            timing = "On the call I started answering ${(SystemClock.elapsedRealtime() - stoppedAt) / 100 / 10.0} s after you stopped. "
            stoppedAt = 0
        }
        speaker?.speak(text, after)
        brain.changed()
    }

    /** A short sound so that the wait does not feel like a dead line. */
    fun filler(korean: Boolean) {
        saying = if (korean) "음." else "Mm."
        speaker?.speak(saying)
    }

    /** Stops him talking. */
    fun hush() {
        speaker?.stop()
    }

    /** What the model should know besides their words. Read once. */
    fun note(): String {
        val note = cutIn + tone?.let(::toneNote).orEmpty()
        cutIn = ""
        tone = null
        return note
    }

    private fun overheard(text: String) {
        if (!active || leaving) return
        lastSound = SystemClock.elapsedRealtime()
        val word = text.trim().lowercase().trimEnd('.', '!', '?', '。', ',')
        if (word in HANG_UP) return leave()
        val talking = speaking
        if ((talking || SystemClock.elapsedRealtime() < echoUntil) && isEcho(text, saying)) {
            speaker?.soften(false)
            return
        }
        // "응" while he talks means carry on, unless he is waiting for a yes or no.
        if (talking && isNod(text) && !brain.waitingForAnswer) {
            speaker?.soften(false)
            return
        }
        if (talking) {
            hush()
            cutIn = "(They cut in while you were saying: \"${saying.take(120)}\". Listen to what they say now.)\n"
            brain.abandon()
            if (isStop(text)) return
        }
        // A nod while he is thinking is not something new to think about.
        if (brain.busy && isNod(text) && !brain.waitingForAnswer) return
        tone = hearing.tone
        lastKorean = languageOf(text) == "ko"
        stoppedAt = SystemClock.elapsedRealtime() - (END_SILENCE * 1000).toLong()
        held = "$held $text".trim()
        holding?.cancel()
        if (unfinished(held)) hold(2200) else reply()
    }

    private fun hold(millis: Long) {
        holding = scope.launch {
            delay(millis)
            reply()
        }
    }

    private fun reply() {
        val words = held
        if (words.isEmpty() || !active || brain.busy) return
        held = ""
        if (kind.value == "video" && !brain.waitingForAnswer && wantsEyes(words)) glance(words) else brain.hear(words)
    }

    /** He has finished a reply: now for anything said in the meantime. */
    fun ready() {
        if (held.isNotEmpty() && holding?.isActive != true) reply()
    }

    private fun attended(on: Boolean) {
        if (on) {
            holding?.cancel()
            // Trail off, as people do, while finding out whether they are cutting in.
            if (speaking) speaker?.soften(true)
        } else {
            scope.launch {
                delay(900)
                speaker?.soften(false)
                if (held.isNotEmpty() && holding?.isActive != true) hold(600)
            }
        }
    }

    /** Takes one picture and answers [words] about it. */
    fun glance(words: String = if (brain.korean) "지금 뭐가 보여?" else "What do you see?") {
        if (kind.value != "video" || brain.busy || wantsPicture.value) return
        asking = words
        if (!words.startsWith("(")) say(if (languageOf(words) == "ko") "잠깐만, 볼게." else "One sec, let me look.")
        wantsPicture.value = true
    }

    /** The picture asked for, saved to [photo], or null if the camera failed. */
    fun saw(photo: String?) {
        wantsPicture.value = false
        val words = asking
        asking = null
        if (words == null || kind.value != "video") return
        if (photo == null) say(if (brain.korean) "카메라를 못 쓰겠어." else "I couldn't use the camera.")
        else brain.look(photo, words)
    }

    /** Something the camera noticed. Read from the camera's thread via the screen. */
    fun noticed(notice: Notice) {
        if (notice == Notice.NOD || notice == Notice.SHAKE) {
            if (kind.value == "video" && brain.waitingForAnswer) brain.confirm(notice == Notice.NOD)
            return
        }
        if (kind.value != "video" || brain.busy || speaking || muted) return
        if (held.isNotEmpty() || brain.waitingForAnswer || wantsPicture.value) return
        val words = remark(notice, lastKorean)
        if (words != null) say(words)
        else glance(
            "(They said nothing. Something new is in front of the camera. In one short, natural sentence " +
                "${if (lastKorean) "of casual Korean " else ""}react to what they seem to be showing you.)",
        )
    }
}
