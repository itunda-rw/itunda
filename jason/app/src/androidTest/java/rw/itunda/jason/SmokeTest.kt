package rw.itunda.jason

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.URL
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on CI's emulator: the app opens, and the model really loads and answers. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun appOpens() {
        ActivityScenario.launch(MainActivity::class.java).use { Thread.sleep(3000) }
    }

    @Test fun modelAnswers() {
        val model = MODELS.first { it.id == "gemma4-e2b" }
        val file = File(context.cacheDir, model.file)
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        try {
            LlmEngine(context).use { llm ->
                llm.load(file.path)
                val hello = runBlocking { llm.send("Say hello in five words.").toList() }.joinToString("")
                Log.i("JasonSmoke", "hello: $hello")
                assertTrue("empty reply", visibleText(hello).isNotBlank())

                llm.newChat()
                val next = runBlocking { llm.send("Say goodbye in five words.").toList() }.joinToString("")
                Log.i("JasonSmoke", "new chat: $next")
                assertTrue("empty reply in a new chat", visibleText(next).isNotBlank())

                // Eyes, as a video call opens them: a big red circle on white.
                val picture = File(context.cacheDir, "circle.jpg")
                val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply {
                    drawColor(Color.WHITE)
                    drawCircle(256f, 256f, 180f, Paint().apply { color = Color.RED })
                }
                picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                llm.load(file.path, vision = true)
                val seen = runBlocking { llm.send("이 사진에 뭐가 보여?", picture.path).toList() }.joinToString("")
                Log.i("JasonSmoke", "seen: $seen")
                assertTrue("saw nothing", visibleText(seen).isNotBlank())
            }
        } finally {
            file.delete()
        }
    }
}
