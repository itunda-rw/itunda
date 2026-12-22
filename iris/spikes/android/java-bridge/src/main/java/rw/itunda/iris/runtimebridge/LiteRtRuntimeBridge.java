package rw.itunda.iris.runtimebridge;

/** Kotlin-metadata-free API shared by the app and the Kotlin 2.3 runtime adapter. */
public final class LiteRtRuntimeBridge {
    private static final String ENGINE_CLASS = "com.google.ai.edge.litertlm.Engine";
    private static final String ADAPTER_CLASS = "rw.itunda.iris.runtimeadapter.RuntimeAdapter";

    public interface TextListener {
        void onText(String text);
        void onComplete();
        void onError(String message);
    }

    public interface Runtime {
        void loadBlocking(String modelPath);
        String statusName();
        void generateBlocking(String prompt, TextListener listener);
        void cancelBlocking();
        void unloadBlocking();
    }

    private LiteRtRuntimeBridge() {}

    public static boolean isEngineClassAvailable() {
        try {
            Class.forName(ENGINE_CLASS, false, LiteRtRuntimeBridge.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError error) {
            return false;
        }
    }

    public static String engineClassName() { return ENGINE_CLASS; }

    public static Runtime createRuntime() {
        try {
            Object instance = Class.forName(ADAPTER_CLASS, true,
                LiteRtRuntimeBridge.class.getClassLoader()).getDeclaredConstructor().newInstance();
            return (Runtime) instance;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Iris local runtime is unavailable", error);
        }
    }
}
