package rw.itunda.iris.spike.bridge

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrisRuntimeBridgeFactoryTest {
    @Test
    fun factoryReturnsOnlyTheJavaBoundary() {
        val bridge = IrisRuntimeBridgeFactory.create()
        assertNotNull(bridge)
        assertTrue(bridge is IrisRuntimeBridge)
        assertTrue(bridge.javaClass.name.endsWith("LiteRtRuntimeBridge"))
    }
}
