package rw.itunda.jason

import android.Manifest
import android.app.Application
import android.content.SharedPreferences
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Gets the ears downloaded and loaded, and decides whether they should be on right now. */
class Hearing(
    private val app: Application,
    private val scope: CoroutineScope,
    private val store: ModelStore,
    private val prefs: SharedPreferences,
    private val screen: Screen,
) {
    /** What the ears need from the rest of Jason. */
    interface Screen {
        val brainReady: Boolean
        val deaf: Boolean
        fun heard(text: String)
        fun attending(on: Boolean)
        fun status(text: String, percent: Int)
        fun offerMobileData(offer: Boolean)
        fun changed()
        fun microphoneFailed()
    }

    private var ears: Ears? = null
    private var job: Job? = null

    var visible = false
        private set
    var listening = false
        private set
    val ready: Boolean get() = ears != null
    val decodeMillis: Long get() = ears?.lastDecode ?: 0

    init {
        ListenService.stopAsked = { set(false) }
    }

    fun mayHear() = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun onScreen(on: Boolean) {
        visible = on
        update()
    }

    /** The microphone button, "stop listening", or the notification. */
    fun set(on: Boolean) {
        prefs.edit().putBoolean("ears", on).remove("earCrashes").apply()
        update()
    }

    /** Listens on screen, and off screen for as long as the listening notification is up. */
    fun update() {
        if (!prefs.getBoolean("introduced", false)) return
        val allowed = prefs.getBoolean("ears", true) && mayHear()
        if (!allowed || (!visible && !ListenService.running)) {
            ears?.stop()
            listening = false
            ListenService.stop(app)
            screen.changed()
            return
        }
        ears?.let {
            start(it)
            return
        }
        if (job?.isActive == true || prefs.getInt("earCrashes", 0) >= 2) return
        job = scope.launch { load() }
    }

    private var onCall = false

    /** A call uses the microphone differently, so it is opened again. */
    fun call(on: Boolean) {
        onCall = on
        ears?.stop()
        update()
    }

    private fun start(ears: Ears) {
        ears.onCall = onCall
        ears.onSpeech = { screen.attending(it) }
        ears.start(
            deaf = { screen.deaf },
            heard = { text -> scope.launch { screen.heard(text) } },
            failed = {
                scope.launch {
                    listening = false
                    ListenService.stop(app)
                    screen.microphoneFailed()
                }
            },
        )
        listening = true
        if (visible) ListenService.start(app)
        screen.changed()
    }

    private suspend fun load() {
        while (EARS.any { withContext(Dispatchers.IO) { store.state(it) } != DownloadState.Ready }) {
            // One download at a time: the brain first.
            if (screen.brainReady) EARS.forEach { file ->
                when (val state = withContext(Dispatchers.IO) { store.state(file) }) {
                    DownloadState.Missing -> store.start(file, wifiOnly = true)?.let {
                        screen.status(it, -1)
                        return
                    }
                    is DownloadState.Failed -> {
                        store.cancel(file)
                        screen.status("My ears didn't download. ${state.reason}", -1)
                        return // tried again the next time Jason is opened
                    }
                    is DownloadState.Running -> if (file == EARS[0]) {
                        val percent = (state.done * 100 / state.total).toInt().coerceIn(0, 100)
                        screen.offerMobileData(state.waiting)
                        screen.status("Getting my ears ready… $percent%", percent)
                    }
                    DownloadState.Ready -> {}
                }
            }
            delay(1500)
        }
        screen.status("", -1)
        if (prefs.getBoolean("earsLoading", false)) {
            prefs.edit().putInt("earCrashes", prefs.getInt("earCrashes", 0) + 1).apply()
        }
        prefs.edit().putBoolean("earsLoading", true).commit()
        try {
            ears = withContext(Dispatchers.IO) { Ears(app, store.file(EARS[0]), store.file(EARS[1])) }
            prefs.edit().remove("earCrashes").apply()
            // Not update(): this job still counts as running.
            ears?.let { if (prefs.getBoolean("ears", true) && visible) start(it) }
        } catch (e: Exception) {
            screen.status("My ears aren't working on this phone. You can still type.", -1)
        } finally {
            prefs.edit().remove("earsLoading").apply()
        }
    }

    fun release() {
        ListenService.stopAsked = null
        ListenService.stop(app)
        ears?.release()
    }
}
