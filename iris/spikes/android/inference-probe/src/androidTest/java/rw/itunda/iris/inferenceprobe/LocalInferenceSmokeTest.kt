package rw.itunda.iris.inferenceprobe

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import rw.itunda.iris.spike.LiteRtLmSpike

/**
 * End-to-end native inference smoke test. CI supplies a checksum-verified model
 * in the app-private files directory and passes its absolute path as an argument.
 */
@RunWith(AndroidJUnit4::class)
class LocalInferenceSmokeTest {
    @Test
    fun loadsPinnedModelAndGeneratesTextOnDevice() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val modelPath = InstrumentationRegistry.getArguments().getString("modelPath")
            ?: error("Missing instrumentation argument: modelPath")
        val model = File(modelPath)
        assertTrue("Model file is missing: $modelPath", model.isFile && model.canRead())
        assertTrue("Model file is unexpectedly small", model.length() > 300_000_000L)

        val runtime = LiteRtLmSpike()
        val output = StringBuilder()
        var completed = false
        try {
            runtime.load(model.absolutePath)
            assertEqualsReady(runtime.status().state.name)
            runtime.generate(
                LiteRtLmSpike.Request(
                    messages = listOf(
                        LiteRtLmSpike.InputMessage(
                            LiteRtLmSpike.Role.USER,
                            "Reply with exactly two words: IRIS READY",
                        ),
                    ),
                    options = LiteRtLmSpike.SamplingOptions(
                        temperature = 0f,
                        topP = 1f,
                        maxOutputTokens = 24,
                    ),
                ),
            ) { event ->
                when (event) {
                    is LiteRtLmSpike.Event.TextDelta -> output.append(event.text)
                    is LiteRtLmSpike.Event.Completed -> completed = true
                    is LiteRtLmSpike.Event.ToolCall -> Unit
                }
            }
            assertTrue("Generation did not emit a completion event", completed)
            assertFalse("Model returned no text", output.toString().isBlank())
            assertTrue("Runtime did not return to READY", runtime.status().state.name == "READY")
        } finally {
            runtime.unload()
        }
    }

    private fun assertEqualsReady(state: String) {
        assertTrue("Expected READY after model load, got $state", state == "READY")
    }
}
