# Iris runtime integration spikes

These are isolated native proof-of-concept projects. They are intentionally outside the main Itunda Android Gradle build and iOS Tuist project so runtime/compiler experiments cannot destabilize Itunda's other apps.

## Android

- Independent Gradle build under `iris/spikes/android`.
- Kotlin Gradle Plugin 2.3.0 and Android Gradle Plugin 8.13.2, isolated from the repository's Kotlin 2.1.20 production build.
- LiteRT-LM Android dependency pinned to 0.21.0.
- The Kotlin spike maps bounded system/user/assistant/tool history, applies sampling options, streams text and tool-call proposals, and exposes model load/unload, status and cancellation. Automatic tool execution is disabled.
- The pinned Qwen3-0.6B INT4 no-think model has been downloaded, SHA-256 verified, loaded and used to generate non-empty text in an Android emulator. See [CI run 50995217814](https://github.com/itunda-rw/itunda/actions/runs/50995217814).
- A separate app using the production Kotlin 2.1.20 compiler can package LiteRT-LM as a runtime-only dependency and initialize the Engine class. That test alone does not establish model inference.
- A new Kotlin 2.3.0 runtime-adapter AAR wraps the spike behind a Java-only `IrisRuntime` API. A separate Kotlin 2.1.20 consumer test now attempts to load the same verified model and generate text through that facade. The result is pending CI; do not treat the bridge as production-ready until it passes.
- The adapter's synchronous Java boundary must be called from a background thread. The production chat integration must preserve cancellation and lifecycle behavior and must not block the UI thread.

## iOS

- Independent Swift Package under `iris/spikes/ios`.
- LiteRT-LM package version pinned to 0.21.0.
- The spike accepts bounded system/user/assistant/tool history and generation options, creates a conversation from prior turns, then sends the final user turn exactly once.
- It exposes model load/unload and runtime status, streams text and tool-call proposals as data, and supports cancellation. Automatic tool execution is disabled and no tools are registered.
- Request checks mirror Iris limits: 1–64 messages, 16,000 UTF-16 code units per message, 64,000 total, temperature 0–2, top-p 0–1, and 1–2,048 output tokens.

Run on a Mac with Xcode 15+:

```sh
cd iris/spikes/ios
swift test
```

For a real iPhone performance test, integrate this package into a temporary iOS host app and run on physical hardware. Simulator performance is not representative.

## CI status and limitations

- CI run [50995217814](https://github.com/itunda-rw/itunda/actions/runs/50995217814) passed the isolated Android compile, the Android emulator model-load/text-generation test, the Kotlin 2.1.20 Engine class-initialization test, and iOS Swift package tests.
- CI run [51043494172](https://github.com/itunda-rw/itunda/actions/runs/51043494172) is queued with the new Kotlin 2.1.20 Java-facade model-inference test. Its outcome is not yet known.
- No model binary is committed. The app downloads the pinned artifact on first launch and verifies its exact size and SHA-256 before promotion.
- Emulator success does not establish performance, memory behavior, native-library compatibility or reliability on the user's Samsung SM-A165N. Physical-device testing remains required.
- These are integration spikes, not production Iris adapters. The production Android app still uses an unavailable inference implementation; the runtime has not yet been connected to chat.
