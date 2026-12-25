package rw.itunda.jason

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

/** Runs on CI's emulator: the app opens, and the small model really loads and answers. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun appOpens() {
        ActivityScenario.launch(MainActivity::class.java).use { Thread.sleep(3000) }
    }

    /** The newer small model: it loads, speaks both languages, and a fresh chat on the same engine still works. */
    @Test fun newSmallModelAnswers() {
        val model = MODELS.first { it.id == "qwen35-08b" }
        val file = File(context.cacheDir, model.file)
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        try {
            LlmEngine(context, DeviceTools(context) {}).use { llm ->
                llm.load(file.path, gpu = false, small = true, threads = 4)
                Log.i("JasonSmoke", "qwen35 speed: ${runBlocking { llm.measure() }} letters a second")
                for ((i, question) in listOf("How are you today?", "오늘 너무 피곤해.", "How are you today?").withIndex()) {
                    if (i == 2) llm.newChat()
                    val reply = runBlocking { llm.send(question).toList() }.joinToString("")
                    Log.i("JasonSmoke", "qwen35 $question -> $reply")
                    assertTrue("empty reply", visibleText(reply).isNotBlank())
                    if (i == 1) assertTrue("not in Korean: $reply", languageOf(reply) == "ko")
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test fun smallModelAnswers() {
        val model = MODELS.first { it.id == "qwen3-06b-q4" }
        val file = File(context.cacheDir, model.file)
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        LlmEngine(context, DeviceTools(context) {}).use { llm ->
            llm.load(file.path, gpu = false, small = true, threads = 4)
            Log.i("JasonSmoke", "test speed: ${runBlocking { llm.measure() }} letters a second")
            val started = System.currentTimeMillis()
            val hello = runBlocking { llm.send("Say hello in five words.").toList() }.joinToString("")
            Log.i("JasonSmoke", "hello after ${System.currentTimeMillis() - started} ms: $hello")
            assertTrue("empty reply", visibleText(hello).isNotBlank())

            // Stopping one answer, or stopping when nothing is being written, must not cut off the next.
            llm.stop()
            runCatching { runBlocking { llm.send("Count to fifty.").collect { llm.stop() } } }
            llm.stop()
            llm.newChat()
            val next = runBlocking { llm.send("Say goodbye in five words.").toList() }.joinToString("")
            Log.i("JasonSmoke", "after stopping: $next")
            assertTrue("cut off after a stop", visibleText(next).isNotBlank())
        }
    }
}
