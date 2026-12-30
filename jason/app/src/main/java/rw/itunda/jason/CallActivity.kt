package rw.itunda.jason

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDateTime

/** Jason's call: it shows over the lock screen, and once answered he says why he rang. */
class CallActivity : Activity() {
    private lateinit var calls: Calls
    private var speaker: Speaker? = null
    private var call: Call? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        calls = Calls(applicationContext)
        show(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    private fun show(intent: Intent) {
        val found = calls.find(intent.getIntExtra("id", 0)) ?: return finish()
        call = found
        if (intent.getBooleanExtra("answer", false)) return answer(found)
        val ko = found.korean
        draw(
            found.about.ifEmpty { if (ko) "전화 왔어" else "Incoming call" },
            (if (ko) "거절" else "Decline") to {
                calls.missed(found.id)
                finish()
            },
            (if (ko) "받기" else "Answer") to { answer(found) },
        )
    }

    private fun answer(found: Call) {
        calls.close(found.id)
        val words = calls.words(found)
        val ko = found.korean
        ChatLog(this).add(mine = false, text = "📞 $words")
        // With the microphone allowed and his ears in place, they can simply talk back.
        val store = ModelStore(applicationContext)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            EARS.all { store.state(it) == DownloadState.Ready }
        ) {
            Ringing(words, found.about, ko).keep(applicationContext)
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            return finish()
        }
        val voice = speaker ?: Speaker(applicationContext).also { speaker = it }
        draw(
            words,
            (if (ko) "다시 듣기" else "Again") to { voice.speak(words) },
            (if (ko) "5분 뒤" else "In 5 min") to {
                calls.book(LocalDateTime.now().plusMinutes(5), found.about, ko)
                finish()
            },
            (if (ko) "끊기" else "Hang up") to { finish() },
        )
        voice.speak(words)
    }

    private fun draw(text: String, vararg buttons: Pair<String, () -> Unit>) {
        val dp = resources.displayMetrics.density
        fun px(value: Int) = (value * dp).toInt()
        val face = ImageView(this).apply {
            runCatching { assets.open("cat/neutral.webp").use { setImageBitmap(android.graphics.BitmapFactory.decodeStream(it)) } }
        }
        val words = TextView(this).apply {
            this.text = text
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(0xFFF9F8FF.toInt())
        }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            buttons.forEachIndexed { i, (label, press) ->
                val main = i == buttons.lastIndex
                addView(
                    Button(context).apply {
                        this.text = label
                        isAllCaps = false
                        textSize = 17f
                        setTextColor(if (main) 0xFF1E1A3A.toInt() else 0xFFF9F8FF.toInt())
                        background = GradientDrawable().apply {
                            cornerRadius = 32 * dp
                            setColor(if (main) 0xFF9690EF.toInt() else 0xFF2C2942.toInt())
                        }
                        setOnClickListener { press() }
                    },
                    LinearLayout.LayoutParams(0, px(64), 1f).apply { setMargins(px(6), 0, px(6), 0) },
                )
            }
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(24), px(20), px(20))
            setBackgroundColor(0xFF100F17.toInt())
            addView(TextView(context).apply { this.text = "Jason"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(0xFFF9F8FF.toInt()) })
            addView(face, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(ScrollView(context).apply { isFillViewport = false; addView(words) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        page.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        setContentView(page)
        keepClearOfBars(window, page, 0xFF100F17.toInt(), false)
    }

    override fun onDestroy() {
        speaker?.shutdown()
        super.onDestroy()
    }
}
