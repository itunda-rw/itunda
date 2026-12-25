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
            LlmEngine(context, DeviceTools(context) {}).use { llm ->
                llm.load(file.path, gpu = false, small = true, threads = 4)
                Log.i("JasonSmoke", "test speed: ${runBlocking { llm.measure() }} letters a second")
                val hello = runBlocking { llm.send("Say hello in five words.").toList() }.joinToString("")
                Log.i("JasonSmoke", "hello: $hello")
                assertTrue("empty reply", visibleText(hello).isNotBlank())

                // Stopping one answer, or stopping when nothing is being written, must not cut off the next.
                llm.stop()
                runCatching { runBlocking { llm.send("Count to fifty.").collect { llm.stop() } } }
                llm.stop()
                llm.newChat()
                val next = runBlocking { llm.send("Say goodbye in five words.").toList() }.joinToString("")
                Log.i("JasonSmoke", "after stopping: $next")
                assertTrue("cut off after a stop", visibleText(next).isNotBlank())

                // A picture: a big red circle on white.
                val picture = File(context.cacheDir, "circle.jpg")
                val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply {
                    drawColor(Color.WHITE)
                    drawCircle(256f, 256f, 180f, Paint().apply { color = Color.RED })
                }
                picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                llm.openEyes("", file.path, false, 4)
                for (question in listOf("What shape and colour is in this picture?", "이 사진에 뭐가 보여?")) {
                    llm.newChat()
                    val started = System.currentTimeMillis()
                    val seen = runBlocking { llm.send(question, picture.path).toList() }.joinToString("")
                    Log.i("JasonSmoke", "saw in ${System.currentTimeMillis() - started} ms: $question => $seen")
                    assertTrue("nothing said about the picture", visibleText(seen).isNotBlank())
                }
                for (call in listOf(null, "audio", "video")) {
                    for (question in listOf("지금 우리 뭐 하고 있어?", "지금 나 보여?", "Are we on a call right now?")) {
                        llm.newChat(scene(call))
                        val said = runBlocking { llm.send(question).toList() }.joinToString("")
                        Log.i("JasonSmoke", "COMPARE ${call ?: "chat"}: $question => $said")
                    }
                }
            }
        } finally {
            file.delete()
        }
    }
}
