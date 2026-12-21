# Iris local AI runtime contract

This is the app-facing boundary for on-device inference on Android and iOS. Runtime selection is tracked in [RUNTIME-EVALUATION.md](RUNTIME-EVALUATION.md).

## What exists now

- Native Kotlin and Swift contracts for runtime status, model load/unload, generation requests, streaming text, structured tool-call events, completion and cancellation.
- Shared request-boundary validation on both platforms: non-empty messages, at most 64 messages, at most 16,000 characters per message, at most 64,000 total characters, bounded temperature/top-p, and an output cap of 2,048 tokens. Every concrete runtime adapter must invoke this validator before native inference.
- Explicit unavailable implementations. The chat UI never simulates an AI response or silently uses a hosted model.
- First native chat interfaces on Android and iOS.
- A model catalogue contract with required source, source-host, license, expected-size, SHA-256 and device-memory metadata. Android now pins the immutable Qwen3-0.6B INT4 no-think artifact; iOS remains empty pending its installer parity work.
- Native model downloaders on Android and iOS. They require explicit license acceptance, HTTPS, approved redirect hosts, sufficient storage and valid metadata; support HTTP Range resume; preserve partial files after interruption; report progress; and verify the final SHA-256 before installation. Android's first-launch setup prompts for Apache-2.0 acceptance, then automatically downloads and verifies the pinned model. The installed file is not yet connected to production inference.
- Model storage helpers use app-private directories and promote only verified files. Partial downloads are never loadable.
- Android's INTERNET permission is present for user-initiated model downloads and future explicitly requested external connectors; local inference itself does not require network access.

## Runtime selection and model candidate

LiteRT-LM 0.21.0 is the first isolated runtime candidate. See [runtime spikes](spikes/README.md). The spikes are separate from the production app projects. CI run #25 passed the isolated Android Kotlin 2.3.0 compile and iOS Swift package tests. A separate Android compatibility run using production Kotlin 2.1.20 failed because LiteRT-LM 0.21.0 uses Kotlin metadata 2.4.0. The spike was restored to its isolated Kotlin 2.3.0 toolchain; no physical-device test has been performed.

The first model candidate for a controlled benchmark is **Qwen3-0.6B INT4 in LiteRT-LM format**. Its community model card identifies Apache-2.0 licensing and a quantized artifact around 332 MB, with LiteRT-LM support across mobile platforms. This is a candidate only, not an approved production download: the exact immutable artifact URL, file size, SHA-256, upstream license notices and Android/iOS runtime compatibility still need to be pinned and verified. See the [model card](https://huggingface.co/litert-community/Qwen3-0.6B-int4).

The model catalogue intentionally remains empty until those checks are complete. Do not use an unpinned `main`-branch download URL or an invented checksum.

## Security and execution rules

1. Model inference must remain on-device.
2. Never add a hosted LLM fallback.
3. A model-produced tool call is untrusted data. A separate native tool router must validate tool name, schema, arguments, permissions, connectivity and confirmation requirements before execution.
4. Tool-call JSON is represented as data; it is not executable code.
5. Cancellation must stop active generation and release runtime resources where supported.
6. Do not persist prompts, responses or memory in logs by default.
7. Never install a model unless its source, license, expected size, SHA-256 and device compatibility have been reviewed.
8. Downloads must use HTTPS and reject or detect redirects to unapproved hosts.
9. Partial downloads stay in app-private storage and are not loadable. Resume only when the server confirms the requested byte range; otherwise restart cleanly.
10. The user must explicitly accept the model license before download begins.
11. Verify a completed model file before promoting it to the installed-model location.
12. Never overwrite or delete a currently loaded model until the runtime has unloaded it.

## Remaining implementation steps

1. Pin and independently verify the exact Qwen3-0.6B INT4 artifact, license notices, byte size and SHA-256.
2. Add focused tests for interrupted/resumed downloads, invalid ranges, wrong checksums, low storage, host redirects, license gating and atomic promotion.
3. Verify the isolated LiteRT-LM spikes with reproducible Android and iOS builds.
4. Connect the model manager to production inference adapters and expose real install/load state in the UI.
5. Add encrypted local conversation storage and user-controlled memory.
6. Add the deterministic tool registry and permission/confirmation gates.
7. Benchmark representative physical devices for memory pressure, load time, time-to-first-token, generation speed, thermal behavior, battery use, language quality and tool-call reliability.


## Download resume validation hardening

The Android and iOS resumable downloaders now validate the complete HTTP `Content-Range` tuple before appending resumed bytes:

- Returned range start must equal the existing partial-file length.
- Returned range end must equal the final expected byte offset.
- Declared representation size must equal the catalogue's exact expected model size.
- A malformed, truncated or mismatched range is rejected before any response bytes are appended.

The existing full-file size and SHA-256 checks remain mandatory before a model can be promoted into installed storage. This does not replace device testing of redirect behavior, interruption recovery, storage exhaustion and atomic promotion.


## Current integration boundary and next milestone

The local conversation store, semantic-memory store and manager screens, per-memory personalization controls, lexical memory-context builder, generation-request builder, and request validator are implemented in the native app layers. The request builder is ready to supply a bounded, user-approved memory context to a local runtime adapter; it is not connected to chat generation yet because no production runtime is available.

The LiteRT-LM spikes now map Iris system/user/assistant/tool history and generation options, validate bounded requests, and send the final user turn once after prior history. Both expose model load/unload, runtime status, generation streaming, cancellation, and tool-call proposals as data with automatic execution disabled. The Android spike serializes lifecycle and generation operations; the iOS actor refuses model replacement or unload while a conversation is active. CI run #25 successfully compiled the isolated Android spike and passed the iOS Swift package tests. They remain proof-of-concept adapters rather than direct implementations of the production interface: retrieved memory context is not yet wired in, app-background behavior is not proven, and physical-device behavior is untested. A deliberate Android build using production Kotlin 2.1.20 failed because LiteRT-LM 0.21.0 publishes Kotlin metadata 2.4.0. Android spike therefore remains isolated in a separate Gradle build using Kotlin Gradle Plugin 2.3.0, while production remains on 2.1.20.

### Required order before production integration

1. Keep the isolated Android spike on its pinned Kotlin 2.3.0 toolchain and resolve the iOS Swift package with the supported Xcode toolchain. CI has verified these isolated builds. Production Android integration is blocked until a safe Kotlin metadata boundary or a fully tested project-wide toolchain upgrade is demonstrated.
2. On both platforms, run the same smoke test against a locally supplied, checksum-verified model: initialize, generate a streamed response, cancel an active response, unload, reload, and repeat offline. Use a physical device for performance conclusions.
3. Reconcile each isolated spike with the production provider-neutral LocalInferenceEngine contract, call the production GenerationRequestValidator before native inference, and align lifecycle/error semantics and streaming events across platforms.
4. Integrate the native memory-generation request builder immediately before adapter generation. Verify that only matching memories with personalization enabled are included, that user/assistant history remains intact, and that no memory is written into logs.
5. Add adapter-level tests for malformed and oversized requests, empty or missing models, cancellation, concurrent generation attempts, unload during generation, corrupt model files, and runtime errors. Keep Android and iOS behavior aligned.
6. Only after both platform adapters pass, pin the exact model artifact metadata and connect the existing model manager to real load/unload state. Never add a hosted inference fallback.

The deterministic tool policy and reminder flows already exist as separate native components. A LiteRT-LM adapter must return tool-call proposals as untrusted data to that policy layer; it must not register automatic tool execution.