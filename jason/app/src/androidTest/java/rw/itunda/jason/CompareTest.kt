package rw.itunda.jason

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.URL
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Temporary: the same questions to both Gemma models. */
@RunWith(AndroidJUnit4::class)
class CompareTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val questions = listOf(
        "오늘 너무 피곤해.",
        "내일 면접이 있어서 떨려.",
        "이번 주말에 뭐 하면 좋을까?",
        "I had a really bad day at work.",
        "My meeting is at 3 and it takes 40 minutes to get there. When should I leave?",
    )

    @Test fun compare() {
        for (model in MODELS) {
            val file = File(context.cacheDir, "compare.litertlm")
            try {
                URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                LlmEngine(context, DeviceTools(context) {}).use { llm ->
                    llm.load(file.path, gpu = false, small = true, threads = 4)
                    for ((i, question) in questions.withIndex()) {
                        llm.newChat()
                        val started = System.currentTimeMillis()
                        val reply = runBlocking { llm.send(question).toList() }.joinToString("")
                        val took = System.currentTimeMillis() - started
                        Log.i("JasonSmoke", "COMPARE ${model.id} Q${i + 1} ${took}ms: ${visibleText(reply).replace('\n', ' ')}")
                    }
                }
            } catch (e: Throwable) {
                Log.i("JasonSmoke", "COMPARE ${model.id} failed: $e")
            } finally {
                file.delete()
            }
        }
    }
}
