package rw.itunda.jason

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.io.File
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Ears hear what Jason's own voice says; eyes read a drawn sign and take a real photo. */
@RunWith(AndroidJUnit4::class)
class SensesTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun download(model: Model): File {
        val file = File(context.cacheDir, model.file)
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    @Test fun earsUnderstandEnglishAndKorean() {
        val ears = Ears(context, download(EARS[0]), download(EARS[1]))
        val voice = loadVoice(context)
        fun hear(sentence: String): String {
            val audio = voice.speakable(sentence, DEFAULT_VOICE)
            val step = audio.sampleRate / 16_000.0
            val speech = FloatArray((audio.samples.size / step).toInt()) { audio.samples[(it * step).toInt()] }
            val all = FloatArray(8000) + speech + FloatArray(24_000)
            val started = System.currentTimeMillis()
            val heard = (all.indices step 512).flatMap { ears.feed(all.copyOfRange(it, minOf(it + 512, all.size))) }
            Log.i("JasonSmoke", "heard '$sentence' as $heard in ${System.currentTimeMillis() - started} ms, tags '${ears.tags}'")
            return heard.joinToString(" ")
        }
        val english = hear("What is on my schedule today?")
        assertTrue(english, "schedule" in english.lowercase())
        val korean = hear("오늘 회의가 몇 시에 있어요?")
        assertTrue(korean, "회의" in korean)
        ears.release()
        voice.release()
    }

    @Test fun keepsCallNotificationUp() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { ListenService.start(it) }
            for (i in 1..50) if (!ListenService.running) Thread.sleep(100)
            assertTrue("listening service did not start", ListenService.running)
            ListenService.stop(context)
        }
    }

    @Test fun eyesReadASign() {
        val sign = Bitmap.createBitmap(900, 400, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 110f }
        Canvas(sign).apply {
            drawColor(Color.WHITE)
            drawText("HELLO JASON", 40f, 150f, paint)
            drawText("회의실", 40f, 320f, paint)
        }
        val seen = lookAt(sign)
        Log.i("JasonSmoke", "seen: $seen")
        assertTrue(seen.text, "HELLO" in seen.text)
    }

    @Test fun eyesTakeAPhoto() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val latch = CountDownLatch(1)
            var photo: Bitmap? = null
            scenario.onActivity { activity ->
                takePhoto(activity, front = false) {
                    photo = it
                    latch.countDown()
                }
            }
            assertTrue(latch.await(30, TimeUnit.SECONDS))
            assertNotNull(photo)
        }
    }
}
