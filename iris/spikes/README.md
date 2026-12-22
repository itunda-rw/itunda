# Iris runtime integration spikes

These are isolated native proof-of-concept projects. They are intentionally outside the main Itunda Android Gradle build and iOS Tuist project so runtime/compiler experiments cannot destabilize Itunda's other apps.

## Android

- Independent Gradle build under this folder.
- Kotlin Gradle Plugin 2.3.0 and Android Gradle Plugin 8.13.2, isolated from the repository's Kotlin 2.1.20 build.
- Exact LiteRT-LM Android dependency: 0.21.0.
- The spike accepts an already-installed local model path, maps system/user/assistant/tool history, applies bounded sampling options, and streams only non-empty text chunks.
- Automatic tool execution is explicitly disabled. If a model proposes a tool call, the spike fails closed instead of executing or silently discarding it.
- The Android spike now has explicit model load/unload, runtime status, serialized lifecycle/generation operations, active-generation cancellation, and text/tool/completion events. It remains isolated from the production app and does not yet implement the production interface types.
- The reflection-only compatibility app compiles with the production Kotlin 2.1.20 toolchain and declares LiteRT-LM as a runtime-only dependency. Its instrumentation test initializes the LiteRT-LM `Engine` class in the target process; it does not load a model or prove JNI inference.
- A Java-only `IrisRuntimeBridge` facade and factory now wrap the Kotlin 2.3.0 implementation. The public AAR surface uses only Java types and JSON strings; LiteRT-LM and Kotlin metadata stay behind the facade. A factory test checks that the facade can instantiate its hidden implementation. This is a boundary experiment, not yet a production AAR or proof that the Kotlin 2.1.20 app can safely execute model inference against the runtime's newer stdlib.

Run on a machine with Android SDK and a compatible JDK:

```sh
cd iris/spikes/android
gradle :spike:assembleDebug
```

## iOS

- Independent Swift Package under this folder.
- Exact LiteRT-LM package version: 0.21.0.
- The spike accepts bounded system/user/assistant/tool history and generation options, creates a conversation from prior turns, then sends the final user turn exactly once.
- It exposes model load/unload and runtime status, streams non-empty text chunks and tool-call proposals as data, and supports cancellation. Automatic tool execution is explicitly disabled and no tools are registered.
- Request checks mirror Iris limits: 1–64 messages, 16,000 UTF-16 code units per message, 64,000 total, temperature 0–2, top-p 0–1, and 1–2,048 output tokens.

Run on a Mac with Xcode 15+:

```sh
cd iris/spikes/ios
swift test
```

For a real iPhone performance test, integrate this package into a temporary iOS host app and run on physical hardware. Simulator performance is not representative.

## CI status and limitations

- Workflow run [#44](https://github.com/itunda-rw/itunda/actions/runs/50675578498) passed the isolated Android LiteRT-LM compile, the iOS Swift package tests, and the Android Kotlin 2.1.20 reflection-app compile/package step.
- The Android emulator portion of run #44 failed before launching the test. The log shows the emulator process exited with: `Software CPU emulation (-accel off) is not supported`. GitHub-hosted Linux runners lack KVM, so the workflow sets `ANDROID_I_WANT_MY_TCG=yes` to explicitly opt into QEMU TCG software CPU emulation. The subsequent run #47 attempt 2 compiled and packaged the compatibility app, but its emulator step remained in progress without a final result in the last observed status. The workflow now gives emulator boot a 10-minute limit, explicitly verifies `sys.boot_completed`, captures ADB properties and recent logcat on failure, and applies a separate 8-minute timeout to instrumentation. These are diagnostic and timeout boundaries, not evidence that the runtime test passed.
- No model binary is committed. A real `Engine.initialize()` test needs a verified, licensed, compatible local model artifact. Class loading is not a substitute for model initialization or inference.
- Physical-device execution and performance still require real Android and iPhone hardware.
- These are integration spikes, not production Iris adapters. They do not yet conform directly to the production `LocalInferenceEngine` types.
