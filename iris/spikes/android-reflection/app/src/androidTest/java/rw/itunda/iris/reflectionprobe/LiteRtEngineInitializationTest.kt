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
}
