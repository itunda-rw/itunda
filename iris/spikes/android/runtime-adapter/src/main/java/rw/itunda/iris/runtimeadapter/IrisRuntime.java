package rw.itunda.iris.runtimeadapter;

import java.util.Objects;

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

    private final RuntimeAdapter delegate = new RuntimeAdapter();

    public void load(String modelPath) {
        delegate.loadBlocking(Objects.requireNonNull(modelPath, "modelPath"));
    }

    public String status() {
        return delegate.statusName();
    }

    public void generate(String prompt, TextListener listener) {
        delegate.generateBlocking(
            Objects.requireNonNull(prompt, "prompt"),
            Objects.requireNonNull(listener, "listener")
        );
    }

    public void cancel() {
        delegate.cancelBlocking();
    }

    public void unload() {
        delegate.unloadBlocking();
    }
}
