package rw.itunda.iris.reflectionprobe

/**
 * Compile-time compatibility probe.
 *
 * This file intentionally has no imports or references to LiteRT-LM types. The runtime
 * dependency is resolved only when this method is called, keeping Kotlin metadata out
 * of the Kotlin 2.1.20 compiler classpath.
 */
internal object LiteRtReflectionProbe {
    fun isRuntimePresent(): Boolean = try {
        Class.forName("com.google.ai.edge.litertlm.Engine", false, Thread.currentThread().contextClassLoader)
        true
    } catch (_: ClassNotFoundException) {
        false
    }
}
