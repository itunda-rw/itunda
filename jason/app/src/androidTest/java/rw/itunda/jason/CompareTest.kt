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

/** Temporary: replays a real conversation to read the answers. */
@RunWith(AndroidJUnit4::class)
class CompareTest {
    @Test fun replay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = MODELS.first { it.id == "gemma4-e2b" }
        val file = File(context.cacheDir, "replay.litertlm")
        URL(model.url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        try {
            LlmEngine(context, DeviceTools(context) {}).use { llm ->
                llm.load(file.path, gpu = false, small = true, threads = 4)
                for (turn in listOf(
                    "안녕", "드라마 하나 추천해 줘", "아까 드라마 추천해준다고 해놓고 안 해줬잖아", "Vivant 같은 두뇌 싸움",
                    "그거 줄거리 알려줘", "오늘 너무 피곤해", "내일 면접이 있어서 떨려", "Can you find me a good restaurant near me?",
                )) {
                    val reply = runBlocking { llm.send(turn).toList() }.joinToString("")
                    Log.i("JasonSmoke", "REPLAY $turn => ${plain(reply).replace('\n', ' ')} || shown: ${honest(plain(reply)).replace('\n', ' ')}")
                }
            }
        } finally {
            file.delete()
        }
    }
}
