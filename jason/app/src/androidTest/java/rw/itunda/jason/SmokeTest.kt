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

    @Test fun smallModelAnswers() {
        val model = MODELS.first { it.id == "qwen3-06b" }
        val file = File(context.cacheDir, model.file)
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        val asked = mutableListOf<Action>()
        LlmEngine(context, DeviceTools(context) { asked += it }).use { llm ->
            llm.load(file.path, gpu = false)
            val hello = runBlocking { llm.send("Say hello in five words.").toList() }.joinToString("")
            Log.i("JasonSmoke", "hello: $hello")
            assertTrue("empty reply", visibleText(hello).isNotBlank())
            // Tool use by a 0.6B model is not guaranteed, so this is logged rather than asserted.
            llm.newChat()
            val timer = runBlocking { llm.send("Start a timer for 90 seconds called tea.").toList() }.joinToString("")
            Log.i("JasonSmoke", "timer: $timer | proposed: ${asked.map { it.question }}")
        }
    }
}
