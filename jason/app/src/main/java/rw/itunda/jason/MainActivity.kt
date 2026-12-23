package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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

/** One screen: Jason. Tap him and talk. */
class MainActivity : ComponentActivity() {
    private val brain: Brain by viewModels()
    lateinit var web: WebView
        private set
    private var recognizer: SpeechRecognizer? = null

    private val askAll = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        brain.onPermissions()
    }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen()
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Alarms are lost if the app is force-stopped, so book again on every open.
        thread { Manager(applicationContext).run() }
        // Voice input only if the phone can do it without sending audio anywhere.
        brain.micAvailable = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)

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
            setBackgroundColor(0xFF4DB8FF.toInt())
        }
        setContentView(root)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { brain.screen.collect { draw(it) } }
        }
        if (savedInstanceState == null) fromReminder(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        fromReminder(intent)
    }

    private fun fromReminder(intent: Intent) {
        if (!intent.getBooleanExtra("reminder", false)) return
        val (title, text) = Manager(applicationContext).lastMessage() ?: return
        brain.showStory("🔔", title, text)
    }

    private fun draw(state: String) {
        if (state.isNotEmpty()) web.evaluateJavascript("window.render && render($state)", null)
    }

    private fun permissions(): Array<String> {
        val wanted = mutableListOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        return wanted.toTypedArray()
    }

    private fun listen() {
        if (Build.VERSION.SDK_INT < 31) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    brain.listening(false)
                    if (text.isNullOrBlank()) brain.say("I didn't catch that.") else brain.hear(text)
                }

                override fun onError(error: Int) {
                    brain.listening(false)
                    brain.say("I didn't catch that. You can also type, or use the microphone on your keyboard.")
                }

                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
            )
        }
        brain.listening(true)
    }

    override fun onDestroy() {
        recognizer?.destroy()
        web.destroy()
        super.onDestroy()
    }

    private inner class Bridge {
        @JavascriptInterface fun ready() = runOnUiThread {
            brain.publish()
            draw(brain.screen.value)
        }
        @JavascriptInterface fun say(text: String) = runOnUiThread { brain.hear(text) }
        @JavascriptInterface fun tap() = runOnUiThread { brain.tap() }
        @JavascriptInterface fun mic() = runOnUiThread { listen() }
        @JavascriptInterface fun choose(id: String) = runOnUiThread {
            if (id == "allow") askAll.launch(permissions()) else brain.choose(id)
        }
    }
}
