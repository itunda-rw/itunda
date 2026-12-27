package rw.itunda.jason

import android.Manifest
import android.app.Application
import android.content.SharedPreferences
import android.content.pm.PackageManager
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Gets the ears downloaded and loaded, and turns them on for calls. */
class Hearing(
    private val app: Application,
    private val scope: CoroutineScope,
    private val store: ModelStore,
    private val prefs: SharedPreferences,
    private val screen: Screen,
) {
    /** What the ears need from the rest of Jason. */
    interface Screen {
        val deaf: Boolean
        fun heard(text: String)
        fun attending(on: Boolean)
        fun status(text: String, percent: Int)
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
    val tone: String? get() = ears?.tone
    val tags: String get() = ears?.tags.orEmpty()

    fun mayHear() = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun onScreen(on: Boolean) {
        visible = on
        // Answering his call, the ears can start before the screen is up.
        if (on && listening) ListenService.start(app)
    }

    private var onCall = false

    /** The ears are loaded for a call and let go after it, to leave the memory free. */
    fun call(on: Boolean) {
        onCall = on
        if (!on) return close()
        ears?.let {
            if (mayHear()) start(it)
            return
        }
        if (job?.isActive == true) return
        job = scope.launch { load() }
    }

    private fun close() {
        job?.cancel()
        listening = false
        ListenService.stop(app)
        val old = ears ?: return
        ears = null
        old.stop()
        thread { old.release() }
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
            EARS.forEach { file ->
                when (val state = withContext(Dispatchers.IO) { store.state(file) }) {
                    DownloadState.Missing -> store.start(file)?.let {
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
                        screen.status("Getting my ears ready… $percent%", percent)
                    }
                    DownloadState.Ready -> {}
                }
            }
            delay(1500)
        }
        screen.status("", -1)
        if (prefs.getInt("earCrashes", 0) >= 3) {
            prefs.edit().putInt("earCrashes", 2).apply()
            return screen.status("My ears closed me a few times. Close other apps and call again.", -1)
        }
        if (prefs.getBoolean("earsLoading", false)) {
            prefs.edit().putInt("earCrashes", prefs.getInt("earCrashes", 0) + 1).apply()
        }
        prefs.edit().putBoolean("earsLoading", true).commit()
        try {
            ears = withContext(Dispatchers.IO) { Ears(app, store.file(EARS[0]), store.file(EARS[1])) }
            prefs.edit().remove("earCrashes").apply()
            // Not update(): this job still counts as running.
            ears?.let { if (onCall && mayHear()) start(it) }
        } catch (e: Exception) {
            screen.status("My ears aren't working on this phone. You can still type.", -1)
        } finally {
            prefs.edit().remove("earsLoading").apply()
        }
    }

    fun release() {
        ListenService.stopAsked = null
        close()
    }
}
