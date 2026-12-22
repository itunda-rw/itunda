package rw.itunda.iris.reflectionprobe

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Stronger than the launcher's non-initializing Class.forName probe:
 * asks ART to initialize LiteRT-LM's Engine class in the target app process.
 *
 * This does not load a model or prove that JNI-backed inference works.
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
     * Loads the separately compiled Kotlin 2.3 implementation through its Java-only
     * AAR surface, then calls into it from the production Kotlin 2.1.20 app process.
     * This verifies binary/stdlib compatibility only; it does not load model weights.
     */
    @Test
    fun javaFacadeCanInstantiateAndReportRuntimeStatus() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val factoryClass = Class.forName(
            "rw.itunda.iris.spike.bridge.IrisRuntimeBridgeFactory",
            true,
            context.classLoader,
        )
        val bridge = factoryClass.getMethod("create").invoke(null)
        val status = bridge.javaClass.getMethod("statusJson").invoke(bridge) as String
        org.junit.Assert.assertTrue(status.contains("MODEL_NOT_INSTALLED"))
    }
}
