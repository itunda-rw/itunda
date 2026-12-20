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

The current latest release observed during this evaluation is v0.21.0 (2026-12-17). Do not use a floating `latest.release` dependency in a reproducible production build; pin and verify an exact version and its artifacts. CI confirms the isolated Kotlin 2.3.0 Android build and iOS Swift package tests pass. A separate test using production Kotlin 2.1.20 fails due to Kotlin metadata 2.4.0 in the Android AAR. This is a known production integration blocker, not a passing compatibility result.

### Why it is promising

It offers first-party Kotlin and Swift APIs without introducing Flutter or React Native. Its manual tool-calling mode can return tool requests to Iris so Iris's own native policy layer—not the model runtime—can authorize and execute them.

### Risks and integration blockers

1. **Swift integration verification:** Google now documents a first-party Swift Package for LiteRT-LM on iOS 15+ and the repository includes a Swift API. We still need to resolve the exact 0.21.0 package, compile it with the project's Tuist/Xcode setup, and test model load, streaming, cancellation and memory pressure on a real iPhone.
2. **Android Kotlin compiler incompatibility (confirmed):** Production uses Kotlin Gradle Plugin 2.1.20. CI compiled the 0.21.0 spike with Kotlin 2.3.0, then a deliberate compatibility run with production Kotlin 2.1.20 failed: the AAR exposes Kotlin metadata 2.4.0 and the compiler can read only through metadata 2.2.0. Google documents 0.16.1 as requiring Kotlin 2.2 or newer; older 0.10.2 is also reported to carry metadata 2.3.0. We have not identified a verified LiteRT-LM release compatible with Kotlin 2.1.20. Do not add LiteRT-LM to the production app while this mismatch remains. Options are a carefully scoped Kotlin/AGP upgrade after full repository CI, or an isolated runtime module with a Java-only boundary; the latter still needs an end-to-end Android packaging/runtime proof.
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

Keep the working Android spike isolated on Kotlin 2.3.0 and investigate two integration paths without changing shared build tooling: (1) compile a separate runtime AAR with a Java-only public facade so production Kotlin does not need to inspect LiteRT-LM Kotlin metadata; or (2) propose a project-wide Kotlin/AGP upgrade only after enumerating and testing all Android modules and React Native included-build constraints. Do not claim either path works until CI compiles the full Iris app and a physical device completes model load/generation/cancellation offline. Keep the existing provider-neutral Iris interfaces as the app-facing boundary.

## Current spike implementation

Native integration spikes now live under [spikes/](spikes/README.md). They are isolated from the main Android and iOS projects and pin LiteRT-LM 0.21.0. Their code is a proof-of-concept only; compilation and physical-device execution have not yet been verified.
