package rw.itunda.iris.runtimeadapter;

import java.util.Objects;
import rw.itunda.iris.runtimebridge.LiteRtRuntimeBridge;

/**
 * Stable Java-only public API for Kotlin 2.1 consumers.
 * Newer Kotlin metadata is kept behind this class boundary.
 */
public final class IrisRuntime {
    public interface TextListener {
        void onText(String text);
        void onComplete();
        void onError(String message);
    }

    private final LiteRtRuntimeBridge.Runtime delegate = new RuntimeAdapter();

    public void load(String modelPath) {
        delegate.loadBlocking(Objects.requireNonNull(modelPath, "modelPath"));
    }

    public String status() {
        return delegate.statusName();
    }

    public void generate(String prompt, TextListener listener) {
        Objects.requireNonNull(listener, "listener");
        delegate.generateBlocking(
            Objects.requireNonNull(prompt, "prompt"),
            new LiteRtRuntimeBridge.TextListener() {
                @Override public void onText(String text) { listener.onText(text); }
                @Override public void onComplete() { listener.onComplete(); }
                @Override public void onError(String message) { listener.onError(message); }
            }
        );
    }

    public void cancel() {
        delegate.cancelBlocking();
    }

    public void unload() {
        delegate.unloadBlocking();
    }
}
