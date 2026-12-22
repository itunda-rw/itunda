package rw.itunda.iris.reflectionprobe

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeNotNull
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import rw.itunda.iris.runtimeadapter.IrisRuntime
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Confirms LiteRT-LM's Engine class can initialize in the target app process.
 * This does not load a model or prove JNI-backed inference.
 */
@RunWith(AndroidJUnit4::class)
class LiteRtEngineInitializationTest {
    @Test
    fun engineClassCanBeInitializedInTargetAppProcess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engineClass = Class.forName(
            "com.google.ai.edge.litertlm.Engine",
            true,
            context.classLoader,
        )

        assertEquals("com.google.ai.edge.litertlm.Engine", engineClass.name)
    }

    /**
     * Exercises the actual Kotlin-metadata-free Java AAR. The Kotlin 2.3
     * implementation is a separate spike module and is not packaged in this AAR.
     */
    @Test
    fun javaOnlyBridgeIsLoadableAndCanResolveEngine() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridgeClass = Class.forName(
            "rw.itunda.iris.runtimebridge.LiteRtRuntimeBridge",
            true,
            context.classLoader,
        )
        assertEquals(
            "com.google.ai.edge.litertlm.Engine",
            bridgeClass.getMethod("engineClassName").invoke(null),
        )
        assertTrue(bridgeClass.getMethod("isEngineClassAvailable").invoke(null) as Boolean)
    }
    /**
     * End-to-end Kotlin 2.1 consumer test through the Java-only facade.
     * CI supplies the verified model path; local runs without it skip this case.
     */
    @Test
    fun javaFacadeLoadsModelAndGeneratesText() {
        val args = InstrumentationRegistry.getArguments()
        val modelPath = args.getString("modelPath")
        assumeNotNull("CI must provide a verified modelPath", modelPath)

        val runtime = IrisRuntime()
        try {
            runtime.load(modelPath!!)
            assertEquals("READY", runtime.status())

            val output = StringBuilder()
            val completed = CountDownLatch(1)
            var failure: String? = null
            runtime.generate("Reply with exactly two words: IRIS READY", object : IrisRuntime.TextListener {
                override fun onText(text: String) { output.append(text) }
                override fun onComplete() { completed.countDown() }
                override fun onError(message: String) { failure = message; completed.countDown() }
            })
            assertTrue("Generation timed out", completed.await(180, TimeUnit.SECONDS))
            assertTrue("Runtime generation failed: $failure", failure == null)
            assertFalse("Model returned no text", output.toString().isBlank())
            assertEquals("READY", runtime.status())
        } finally {
            runtime.unload()
        }
    }

}
