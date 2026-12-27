package rw.itunda.jason

import android.Manifest
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.io.File
import java.net.URL
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveCallTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun download(model: Model): File {
        val file = File(context.cacheDir, model.file)
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    /** The ears hear what Jason's own voice says, in both languages. */
    @Test fun earsUnderstandEnglishAndKorean() {
        val ears = Ears(context, download(EARS[0]), download(EARS[1]))
        val voice = loadVoice(context)
        fun hear(sentence: String): String {
            val audio = voice.speakable(sentence, 1)
            val step = audio.sampleRate / 16_000.0
            val speech = FloatArray((audio.samples.size / step).toInt()) { audio.samples[(it * step).toInt()] }
            val all = FloatArray(8000) + speech + FloatArray(24_000)
            val heard = (all.indices step 512).flatMap { ears.feed(all.copyOfRange(it, minOf(it + 512, all.size))) }
            Log.i("JasonSmoke", "heard '$sentence' as $heard, tags '${ears.tags}'")
            return heard.joinToString(" ")
        }
        val english = hear("What is on my schedule today?")
        assertTrue(english, "schedule" in english.lowercase())
        val korean = hear("오늘 회의가 몇 시에 있어요?")
        assertTrue(korean, "회의" in korean)
        ears.release()
        voice.release()
    }

    /** A video call opens its screen, then ends and is listed in the chat. */
    @Test fun aVideoCallStartsAndEnds() {
        ChatLog(context).clear()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var brain: Brain? = null
            scenario.onActivity {
                brain = ViewModelProvider(it)[Brain::class.java]
                brain!!.call.start(video = true)
            }
            Thread.sleep(4000)
            scenario.onActivity {
                assertTrue("no call", brain!!.call.active)
                assertTrue(brain!!.screen.value, "\"call\":\"video\"" in brain!!.screen.value)
                brain!!.call.end()
            }
            Thread.sleep(1000)
            assertTrue(ChatLog(context).all().toString().contains("영상통화"))
        }
        ChatLog(context).clear()
    }

    /** Picking up a call he made opens a conversation that says why, and offers to ring again. */
    @Test fun answeringHisCallStartsAConversation() {
        ChatLog(context).clear()
        Ringing("좋은 아침! 일어날 시간이야.", "", korean = true).keep(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(3000)
            var brain: Brain? = null
            scenario.onActivity { brain = ViewModelProvider(it)[Brain::class.java] }
            scenario.onActivity {
                assertTrue("no call", brain!!.call.active)
                assertTrue(brain!!.screen.value, "5분 뒤 다시" in brain!!.screen.value)
                brain!!.call.end()
            }
        }
        ChatLog(context).clear()
    }
}
