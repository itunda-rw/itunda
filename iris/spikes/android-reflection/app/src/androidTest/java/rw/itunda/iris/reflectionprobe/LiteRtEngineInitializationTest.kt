package rw.itunda.iris.reflectionprobe

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
}
