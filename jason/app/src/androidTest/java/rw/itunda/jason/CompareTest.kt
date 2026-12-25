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

/** Temporary: the same questions to each candidate small model, to choose which one to teach. */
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
        val models = listOf("qwen3-06b-q4", "qwen35-08b").map { id -> MODELS.first { it.id == id }.let { it.id to it.url } } +
            ("lfm25-350m" to "https://huggingface.co/litert-community/LFM2.5-350M/resolve/main/LFM2.5-350M_int8.litertlm")
        for ((name, url) in models) {
            val file = File(context.cacheDir, "compare.litertlm")
            try {
                URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                LlmEngine(context, DeviceTools(context) {}).use { llm ->
                    for ((i, question) in questions.withIndex()) {
                        // A new engine each time: some of these carry answers over between chats.
                        llm.load(file.path, gpu = false, small = true, threads = 4)
                        val started = System.currentTimeMillis()
                        val reply = runBlocking { llm.send(question).toList() }.joinToString("")
                        val took = System.currentTimeMillis() - started
                        Log.i("JasonSmoke", "COMPARE $name Q${i + 1} ${took}ms: ${visibleText(reply).replace('\n', ' ')}")
                    }
                }
            } catch (e: Throwable) {
                Log.i("JasonSmoke", "COMPARE $name failed: $e")
            } finally {
                file.delete()
            }
        }
    }
}
