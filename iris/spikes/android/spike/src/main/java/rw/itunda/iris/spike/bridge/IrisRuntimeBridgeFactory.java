package rw.itunda.iris.spike.bridge;

/** Loads the Kotlin 2.3 implementation without exposing its metadata to consumers. */
public final class IrisRuntimeBridgeFactory {
    private IrisRuntimeBridgeFactory() {}

    public static IrisRuntimeBridge create() {
        try {
            Class<?> implementation = Class.forName(
                "rw.itunda.iris.spike.bridge.internal.LiteRtRuntimeBridge"
            );
            return (IrisRuntimeBridge) implementation.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("LiteRT-LM bridge could not be created.", error);
        }
    }
}
