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
            }
        } finally {
            file.delete()
        }
    }
}
