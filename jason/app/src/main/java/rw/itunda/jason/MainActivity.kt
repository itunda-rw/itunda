package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlin.concurrent.thread
import kotlinx.coroutines.launch

/** One screen: Jason. Tap him and talk. */
class MainActivity : ComponentActivity() {
    private val brain: Brain by viewModels()
    lateinit var web: WebView
        private set

    private var view = "talk"
    private val compass by lazy { Compass(this) { web.evaluateJavascript("window.turn&&turn($it)", null) } }
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = web.evaluateJavascript("goBack()", null)
    }

    private fun show(name: String) {
        view = name
        back.isEnabled = name != "talk"
        fullScreen(name != "chat")
        if (name == "screen") compass.start() else compass.stop()
    }

    private val askAll = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        brain.onPermissions()
        brain.updateEars()
    }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) brain.setListening(true) else brain.say("Okay. You can still type to me.")
    }
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        val request = brain.looking.value ?: return@registerForActivityResult
        if (it) look(request) else {
            brain.looking.value = null
            brain.say("I need the camera for that. You can allow it in Android Settings.")
        }
    }

    private lateinit var camera: CallCamera

    private fun look(request: Quick.Look) =
        if (camera.active) camera.snap { brain.saw(it, request) } else takePhoto(this, request.front) { brain.saw(it, request) }

    private var wantedVideo = false
    private val askCall = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // A refused camera makes it a voice call.
        brain.startCall(wantedVideo && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }

    private fun call(video: Boolean) {
        wantedVideo = video
        val wanted = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { video })
        if (wanted.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) brain.startCall(video)
        else askCall.launch(wanted.toTypedArray())
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Alarms are lost if the app is force-stopped, so book again on every open.
        thread { Manager(applicationContext).run() }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            // Only the bundled page is ever shown, so only it can reach the bridge.
            settings.blockNetworkLoads = true
            addJavascriptInterface(Bridge(), "Android")
            loadUrl("file:///android_asset/jason.html")
        }
        val root = FrameLayout(this).apply {
            addView(web)
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                    WindowInsets.CONSUMED
                } else insets
            }
            fitsSystemWindows = Build.VERSION.SDK_INT < 30
            setBackgroundColor(0xFF0D0B16.toInt())
        }
        setContentView(root)
        camera = CallCamera(this, root)
        lifecycleScope.launch {
            brain.call.collect { kind ->
                web.keepScreenOn = kind != null
                if (kind == "video") camera.start() else camera.stop()
            }
        }
        onBackPressedDispatcher.addCallback(this, back)
        fullScreen(true)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { brain.screen.collect { draw(it) } }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                brain.acting.collect { web.evaluateJavascript("window.lip&&$it", null) }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                brain.looking.collect { request ->
                    if (request == null) return@collect
                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) look(request)
                    else askCamera.launch(Manifest.permission.CAMERA)
                }
            }
        }
        lifecycleScope.launch {
            brain.leave.collect { gone ->
                if (!gone) return@collect
                overLockScreen(false)
                moveTaskToBack(true)
            }
        }
        if (savedInstanceState == null) fromReminder(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        fromReminder(intent)
    }

    /** A call may show on top of the lock screen, like any other call. */
    private fun overLockScreen(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(on)
            setTurnScreenOn(on)
        }
    }

    private fun fromReminder(intent: Intent) {
        intent.getStringExtra(Reach.RINGING)?.let {
            overLockScreen(true)
            return brain.ring(it)
        }
        intent.getStringExtra(Reach.ANSWER)?.let {
            overLockScreen(true)
            return brain.answerCall(it)
        }
        if (intent.hasExtra(Reach.CHAT)) {
            web.evaluateJavascript("window.openChat && openChat()", null)
            return
        }
        if (!intent.getBooleanExtra("reminder", false)) return
        val (title, text) = Manager(applicationContext).lastMessage() ?: return
        brain.showStory("🔔", title, text)
    }

    private fun draw(state: String) {
        if (state.isEmpty()) return
        web.evaluateJavascript("window.render && render($state)", null)
    }

    private fun permissions(): Array<String> {
        val wanted = mutableListOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        wanted += Manifest.permission.RECORD_AUDIO
        return wanted.toTypedArray()
    }

    override fun onStart() {
        super.onStart()
        brain.onScreen(true)
        show(view)
    }

    override fun onStop() {
        compass.stop()
        brain.onScreen(false)
        super.onStop()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    private inner class Bridge {
        @JavascriptInterface fun ready() = runOnUiThread {
            brain.publish()
            draw(brain.screen.value)
            if (intent.hasExtra(Reach.CHAT)) web.evaluateJavascript("openChat()", null)
        }
        @JavascriptInterface fun say(text: String) = runOnUiThread { brain.text(text) }
        @JavascriptInterface fun reply(text: String, quote: String, mine: Boolean) = runOnUiThread { brain.text(text, quote, mine) }
        @JavascriptInterface fun typing() = runOnUiThread { brain.typing() }
        @JavascriptInterface fun call(video: Boolean) = runOnUiThread { this@MainActivity.call(video) }
        @JavascriptInterface fun mute() = runOnUiThread { brain.muteCall() }
        @JavascriptInterface fun flip() = runOnUiThread { camera.flip() }
        @JavascriptInterface fun look() = runOnUiThread { brain.lookNow() }
        @JavascriptInterface fun view(name: String) = runOnUiThread { show(name) }
        @JavascriptInterface fun screen(on: Boolean) = runOnUiThread { brain.showScreen(on) }
        @JavascriptInterface fun chat(open: Boolean) = runOnUiThread { brain.openChat(open) }
        @JavascriptInterface fun tap() = runOnUiThread { brain.tap() }
        @JavascriptInterface fun mic() = runOnUiThread { brain.toggleListening() }
        @JavascriptInterface fun choose(id: String) = runOnUiThread {
            when (id) {
                "allow" -> askAll.launch(permissions())
                "hear" -> askMic.launch(Manifest.permission.RECORD_AUDIO)
                else -> brain.choose(id)
            }
        }
    }
}
