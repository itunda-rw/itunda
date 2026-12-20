# Iris on-device runtime evaluation

**Status:** Evaluation in progress. No runtime is selected or integrated yet.

## Current leading candidate: LiteRT-LM

As of 2026-12-21, Google lists LiteRT-LM as its production-ready LLM orchestration layer. Its current documentation advertises:

- Kotlin API marked stable for Android.
- Swift API marked early preview for iOS.
- CPU and GPU execution on both Android and iOS; NPU support is currently listed for Android.
- Streaming generation, multimodal inputs and model-dependent tool calling.
- Support for Gemma, Llama, Phi and Qwen families.

Official references:
- iOS package and platform setup: https://developers.google.com/edge/litert/overview
- Overview and platform/API status: https://developers.google.com/edge/litert-lm/overview
- Kotlin API: https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md
- Swift API: https://developers.google.com/edge/litert-lm/swift
- Releases: https://github.com/google-ai-edge/LiteRT-LM/releases

The current latest release observed during this evaluation is v0.21.0 (2026-12-17). Do not use a floating `latest.release` dependency in a reproducible production build; pin and verify an exact version and its artifacts. CI run [#50676908594](https://github.com/itunda-rw/itunda/actions/runs/50676908594) completed successfully across all three jobs: isolated Android Kotlin 2.3.0 spike compilation, iOS Swift package tests, and an Android Kotlin 2.1.20 reflection-only app build/package plus emulator instrumentation. The emulator test initializes `com.google.ai.edge.litertlm.Engine` in the target app process using `Class.forName(..., initialize=true, ...)`. This is meaningful runtime class-initialization evidence for the runtime-only dependency boundary, but it does not load a model, prove JNI-backed inference, or establish production Kotlin API compatibility. The follow-up diagnostic workflow run [#50678502289](https://github.com/itunda-rw/itunda/actions/runs/50678502289) has passed the isolated Android compile and iOS tests; its Android compatibility package step passed and the emulator instrumentation step is currently running. Its final result is not yet available.

### Why it is promising

It offers first-party Kotlin and Swift APIs without introducing Flutter or React Native. Its manual tool-calling mode can return tool requests to Iris so Iris's own native policy layer—not the model runtime—can authorize and execute them.

### Risks and integration blockers

1. **Swift integration verification:** Google now documents a first-party Swift Package for LiteRT-LM on iOS 15+ and the repository includes a Swift API. We still need to resolve the exact 0.21.0 package, compile it with the project's Tuist/Xcode setup, and test model load, streaming, cancellation and memory pressure on a real iPhone.
2. **Android Kotlin compiler compatibility (partially mitigated, runtime unverified):** Production uses Kotlin Gradle Plugin 2.1.20. A direct typed dependency on LiteRT-LM 0.21.0 exposes Kotlin metadata newer than the production compiler can read. CI run #40 shows that a reflection-only consumer app can compile and package with Kotlin 2.1.20 when LiteRT-LM is `runtimeOnly` and stdlib is pinned to 2.1.20. This probe avoids all compile-time references to LiteRT-LM Kotlin APIs. It does not prove that the runtime can load or execute against the pinned stdlib; newer stdlib calls could fail at runtime. The instrumented Engine class-initialization test has now passed on a GitHub-hosted Android emulator in run #50676908594. The diagnostic rerun is in progress. Even a pass does not prove JNI-backed inference; follow with a real local-model generation test. Do not add the runtime to the production app until that test passes. A Java-only facade remains an alternative if reflection-only packaging is not viable.
3. **Model packaging and storage:** Model files are large. Keep them out of the base APK/IPA; Iris needs its own on-demand model manager, checksum verification, atomic installation, free-space checks and deletion flow.
4. **Tool safety:** Disable automatic tool execution. Model output is untrusted. All tool requests must pass through Iris's deterministic native router and confirmation gates.
5. **Performance claims:** Vendor benchmark figures are useful for selecting test devices, not guarantees for Iris. They are not independent tests of our prompts, target devices or memory limits.

## Alternatives to keep in the spike

| Runtime | Strength | Cost / risk | Current role |
|---|---|---|---|
| LiteRT-LM | Native Kotlin and Swift APIs; streaming; tools; broad model support | Swift preview; Android Kotlin compiler compatibility must be checked | First candidate to spike |
| llama.cpp | Mature C/C++ ecosystem, GGUF model support, broad mobile community | Native build and JNI/Swift bridging, separate platform tuning and tool orchestration | Fallback candidate if Swift preview or packaging blocks us |
| ExecuTorch | PyTorch mobile/edge ecosystem and optimized kernels | More model export/build pipeline work; mobile LLM integration is more involved | Secondary research candidate |

No candidate is approved for production until both platforms pass the same acceptance suite.

## Required spike and acceptance suite

Use a small, same-family model artifact supported by both platform builds. Test on at least one representative mid-range Android phone and one supported iPhone, then repeat on a higher-end device.

Record:
- Device model, OS version, RAM and available storage.
- Exact runtime version, model identifier, model format, quantization and SHA-256.
- Cold model load time and warm reload time.
- Time to first token and steady-state decode tokens/second.
- Peak resident memory during load and long-context generation.
- Battery/thermal behavior over a 10-minute repeated workload.
- Cancellation latency and whether native resources are released.
- Offline operation with network disabled.
- English, Korean and Japanese response quality.
- Structured tool-call correctness, malformed-call handling and parallel-call behavior.
- Recovery from low storage, corrupted model files, app backgrounding and process termination.

### Release gates

- No network traffic is required for model inference.
- No model output can execute an OS action or external request without native validation.
- Streaming and cancellation work on both platforms.
- Model installation is integrity-checked and recoverable.
- The app remains responsive during model loading and generation.
- No unacceptable thermal throttling, crashes or memory pressure on the declared minimum device tier.

## Immediate next step

Keep the working Android spike isolated on Kotlin 2.3.0. CI run #50676908594 passed the reflection-only Kotlin 2.1.20 packaging probe and the Android emulator Engine class-initialization instrumentation test; diagnostic rerun #50678502289 remains in progress. Next, test actual model loading, local generation and cancellation with a checksum-verified model artifact. If that fails, investigate a separate runtime AAR with a Java-only facade or a carefully scoped Kotlin/AGP upgrade after enumerating and testing all Android modules and React Native included-build constraints. Do not change shared build tooling or add LiteRT-LM to the production app until full Iris builds and offline physical-device tests pass. Keep the existing provider-neutral Iris interfaces as the app-facing boundary.

## Current spike implementation

Native integration spikes now live under [spikes/](spikes/README.md). They are isolated from the main Android and iOS projects and pin LiteRT-LM 0.21.0. CI has verified isolated Android compilation and iOS package tests; an Android emulator has initialized the `Engine` class. The spikes remain proof-of-concept code: no model has been loaded, no inference has been demonstrated, and no physical-device execution or performance has been verified.
