package rw.itunda.iris.runtimebridge;

/**
 * Kotlin-metadata-free entry point for apps compiled with Kotlin 2.1.
 *
 * LiteRT-LM is discovered reflectively so this library's public ABI remains
 * ordinary Java bytecode. Runtime dependency resolution and native loading
 * remain the responsibility of the consuming Android application.
 */
public final class LiteRtRuntimeBridge {
    private static final String ENGINE_CLASS = "com.google.ai.edge.litertlm.Engine";

    private LiteRtRuntimeBridge() {}

    public static boolean isEngineClassAvailable() {
        try {
            Class.forName(ENGINE_CLASS, false, LiteRtRuntimeBridge.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError error) {
            return false;
        }
    }

    public static String engineClassName() {
        return ENGINE_CLASS;
    }
}
