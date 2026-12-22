package rw.itunda.iris.spike.bridge;

/**
 * Java-only binary boundary for consuming LiteRT-LM from Iris's Kotlin 2.1.20 app.
 * No LiteRT-LM or Kotlin types cross this interface.
 */
public interface IrisRuntimeBridge {
    String statusJson();
    void load(String verifiedModelPath) throws Exception;
    void unload() throws Exception;
    void generate(String requestJson, IrisRuntimeEventListener listener) throws Exception;
    void cancel() throws Exception;
}
