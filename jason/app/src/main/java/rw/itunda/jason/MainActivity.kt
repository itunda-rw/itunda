package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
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
import kotlinx.coroutines.launch

/** A chat with Jason, and a page for today. */
class MainActivity : ComponentActivity() {
    private val brain: Brain by viewModels()
    lateinit var web: WebView
        private set

    private val askAll = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        brain.onPermissions()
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
            setBackgroundColor(0xFF100F17.toInt())
        }
        setContentView(root)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { brain.screen.collect { draw(it) } }
        }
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
        @JavascriptInterface fun addEvent(title: String, start: String) = runOnUiThread { brain.addEvent(title, start) }
        @JavascriptInterface fun addTask(task: String) = runOnUiThread { brain.addTask(task) }
        @JavascriptInterface fun finishTask(task: String) = runOnUiThread { brain.finishTask(task) }
        @JavascriptInterface fun forget(fact: String) = runOnUiThread { brain.forget(fact) }
        @JavascriptInterface fun choose(id: String) = runOnUiThread {
            when (id) {
                "allow" -> askAll.launch(permissions())
                else -> brain.choose(id)
            }
        }
    }
}
