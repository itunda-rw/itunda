package rw.itunda.iris.reflectionprobe

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeNotNull
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import rw.itunda.iris.runtimebridge.LiteRtRuntimeBridge
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiteRtEngineInitializationTest {
    @Test
    fun engineClassCanBeInitializedInTargetAppProcess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engineClass = Class.forName("com.google.ai.edge.litertlm.Engine", true, context.classLoader)
        assertEquals("com.google.ai.edge.litertlm.Engine", engineClass.name)
    }

    @Test
    fun javaOnlyBridgeIsLoadableAndCanResolveEngine() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridgeClass = Class.forName(
            "rw.itunda.iris.runtimebridge.LiteRtRuntimeBridge", true, context.classLoader,
        )
        assertEquals(
            "com.google.ai.edge.litertlm.Engine",
            bridgeClass.getMethod("engineClassName").invoke(null),
        )
        assertTrue(bridgeClass.getMethod("isEngineClassAvailable").invoke(null) as Boolean)
    }

    @Test
    fun javaFacadeLoadsModelAndGeneratesText() {
        val modelPath = InstrumentationRegistry.getArguments().getString("modelPath")
        assumeNotNull(modelPath)
        val runtime = LiteRtRuntimeBridge.createRuntime()
        try {
            runtime.loadBlocking(modelPath!!)
            assertEquals("READY", runtime.statusName())
            val output = StringBuilder()
            val completed = CountDownLatch(1)
            var failure: String? = null
            runtime.generateBlocking("Reply with exactly two words: IRIS READY",
                object : LiteRtRuntimeBridge.TextListener {
                    override fun onText(text: String) { output.append(text) }
                    override fun onComplete() { completed.countDown() }
                    override fun onError(message: String) { failure = message; completed.countDown() }
                })
            assertTrue("Generation timed out", completed.await(180, TimeUnit.SECONDS))
            assertTrue("Runtime generation failed: $failure", failure == null)
            assertFalse("Model returned no text", output.toString().isBlank())
            assertEquals("READY", runtime.statusName())
        } finally {
            runtime.unloadBlocking()
        }
    }
}
