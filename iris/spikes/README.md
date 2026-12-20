# Iris runtime integration spikes

These are isolated native proof-of-concept projects. They are intentionally outside the main Itunda Android Gradle build and iOS Tuist project so runtime/compiler experiments cannot destabilize Itunda's other apps.

## Android

- Independent Gradle build under this folder.
- Kotlin Gradle Plugin 2.3.0 and Android Gradle Plugin 8.13.2, isolated from the repository's Kotlin 2.1.20 build.
- Exact LiteRT-LM Android dependency: 0.21.0.
- The spike accepts an already-installed local model path, maps system/user/assistant/tool history, applies bounded sampling options, and streams only non-empty text chunks.
- Automatic tool execution is explicitly disabled. If a model proposes a tool call, the spike fails closed instead of executing or silently discarding it.
- The Android spike now has explicit model load/unload, runtime status, serialized lifecycle/generation operations, active-generation cancellation, and text/tool/completion events. It remains isolated from the production app and does not yet implement the production interface types.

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

## Important limitations

- These are integration spikes, not production Iris adapters.
- No model binary is committed. Place a compatible `.litertlm` file in app-private storage and pass its path/URL.
- GitHub Actions run #25 successfully compiled the isolated Android spike and passed the iOS Swift package tests. Run #40 also passed the isolated Android spike compile and compiled/packaged the reflection-only Android consumer app using production Kotlin 2.1.20 with LiteRT-LM as a runtime-only dependency. This does not initialize LiteRT-LM or prove runtime compatibility; emulator/device smoke testing is still required. The iOS job in run #40 was queued when last checked. Physical-device execution and performance still require real Android and iPhone hardware.
- Both spikes cover the lifecycle shape expected by Iris (load, unload, status, generate, cancel) while remaining isolated from production app dependencies. Run #25 verified the isolated Android compile and iOS package tests. They do not yet conform directly to the production `LocalInferenceEngine` types, and no physical-device test has been completed.
