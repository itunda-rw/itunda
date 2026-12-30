package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlin.concurrent.thread
import java.io.File
import kotlinx.coroutines.launch

/** A chat with Jason, and calls with him. */
class MainActivity : ComponentActivity() {
    private val brain: Brain by viewModels()
    lateinit var web: WebView
        private set

    private val askAll = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        brain.onPermissions()
    }

    private lateinit var camera: CallCamera
    private var wantedVideo = false
    private val askCall = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // A refused camera makes it a voice call; a refused microphone, no call.
        brain.call.start(wantedVideo && allowed(Manifest.permission.CAMERA))
    }

    private fun allowed(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun call(video: Boolean) {
        wantedVideo = video
        val wanted = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { video })
        if (wanted.all(::allowed)) brain.call.start(video) else askCall.launch(wanted.toTypedArray())
    }

    /** Saves a picture from the call, small enough to be quick to look at. */
    private fun keep(picture: Bitmap?): String? {
        if (picture == null) return null
        val scale = minOf(1f, 768f / maxOf(picture.width, picture.height))
        val small = Bitmap.createScaledBitmap(picture, (picture.width * scale).toInt(), (picture.height * scale).toInt(), true)
        val file = File(cacheDir, "look.jpg")
        return runCatching {
            file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            file.path
        }.getOrNull()
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Alarms are lost if the app is force-stopped, so book again on every open.
        thread {
            Manager(applicationContext).run()
            Calls(applicationContext).rebook()
        }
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
            setBackgroundColor(0xFF100F17.toInt())
        }
        setContentView(root)
        camera = CallCamera(this, root, { brain.call.noticed(it) }, { brain.waitingForAnswer }, { brain.busy || brain.call.speaking })
        lifecycleScope.launch {
            brain.call.kind.collect { kind ->
                web.keepScreenOn = kind != null
                // A call he made showed over the lock screen; the chat behind it must not.
                if (kind == null && overLock) {
                    showOverLock(false)
                    moveTaskToBack(true)
                }
                if (kind == "video") camera.start() else camera.stop()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                brain.call.wantsPicture.collect { wanted -> if (wanted) camera.snap { brain.call.saw(keep(it)) } }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { brain.screen.collect { draw(it) } }
        }
        pickUp()
    }

    private var overLock = false

    private fun showOverLock(on: Boolean) {
        overLock = on
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(on)
            setTurnScreenOn(on)
        }
    }

    private fun pickUp() {
        val ringing = Ringing.take(applicationContext) ?: return
        showOverLock(true)
        brain.call.answer(ringing)
        if (!brain.call.active) showOverLock(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pickUp()
    }

    override fun onResume() {
        super.onResume()
        pickUp()
    }

    private fun draw(state: String) {
        if (state.isEmpty()) return
        web.evaluateJavascript("window.render && render($state)", null)
    }

    private fun permissions(): Array<String> {
        val wanted = mutableListOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        return wanted.toTypedArray()
    }

    override fun onStart() {
        super.onStart()
        askAllowance(this)
        brain.onScreen(true)
    }

    override fun onStop() {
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
        }
        @JavascriptInterface fun say(text: String) = runOnUiThread { brain.text(text) }
        @JavascriptInterface fun reply(text: String, quote: String, mine: Boolean) = runOnUiThread { brain.text(text, quote, mine) }
        @JavascriptInterface fun typing() = runOnUiThread { brain.typing() }
        @JavascriptInterface fun map() = runOnUiThread { MapActivity.open(this@MainActivity) }
        @JavascriptInterface fun call(video: Boolean) = runOnUiThread { this@MainActivity.call(video) }
        @JavascriptInterface fun hangUp() = runOnUiThread { brain.call.end() }
        @JavascriptInterface fun mute() = runOnUiThread { brain.call.mute() }
        @JavascriptInterface fun flip() = runOnUiThread { camera.flip() }
        @JavascriptInterface fun look() = runOnUiThread { brain.call.glance() }
        @JavascriptInterface fun choose(id: String) = runOnUiThread {
            when (id) {
                "allow" -> askAll.launch(permissions())
                else -> brain.choose(id)
            }
        }
    }
}
