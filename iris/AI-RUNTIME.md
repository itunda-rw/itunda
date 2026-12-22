# Iris local AI runtime contract

This is the app-facing boundary for on-device inference on Android and iOS. Runtime selection is tracked in [RUNTIME-EVALUATION.md](RUNTIME-EVALUATION.md).

## What exists now

- Native Kotlin and Swift contracts for runtime status, model load/unload, generation requests, streaming text, structured tool-call events, completion and cancellation.
- Shared request-boundary validation on both platforms: non-empty messages, at most 64 messages, at most 16,000 characters per message, at most 64,000 total characters, bounded temperature/top-p, and an output cap of 2,048 tokens. Every concrete runtime adapter must invoke this validator before native inference.
- Explicit unavailable implementations. The chat UI never simulates an AI response or silently uses a hosted model.
- First native chat interfaces on Android and iOS.
- A model catalogue contract with required source, source-host, license, expected-size, SHA-256 and device-memory metadata. Android pins the immutable Qwen3-0.6B INT4 no-think artifact; iOS still has no production model catalogue or first-launch installer integration.
- Native model downloaders on Android and iOS. Android first launch automatically downloads the pinned model, resumes interrupted transfers, checks size and SHA-256, and promotes only the verified file. The app currently passes the licence-acceptance flag internally rather than showing a separate model-specific acceptance screen; a clear general first-run licence notice must be confirmed before release. iOS currently blocks redirects and needs a reviewed Hugging Face CDN allowlist before it can use the same source. The installed file is not yet connected to production inference.
- Model storage helpers use app-private directories and promote only verified files. Partial downloads are never loadable.
- Android's INTERNET permission is present for user-initiated model downloads and future explicitly requested external connectors; local inference itself does not require network access.

## Runtime selection and model candidate

LiteRT-LM 0.21.0 is the first isolated runtime candidate. See [runtime spikes](spikes/README.md). The spikes are separate from the production app projects. CI run #25 passed the isolated Android Kotlin 2.3.0 compile and iOS Swift package tests. A reflection-only compatibility app using production Kotlin 2.1.20 has compiled and packaged LiteRT-LM as a runtime-only dependency, and an emulator test initialized the Engine class. This proves class loading only—not model initialization, JNI inference, or runtime compatibility during generation. No physical-device test has been performed.

The first model candidate for a controlled benchmark is **Qwen3-0.6B INT4 in LiteRT-LM format**. Its community model card identifies Apache-2.0 licensing and a quantized artifact around 332 MB, with LiteRT-LM support across mobile platforms. This is a candidate only, not an approved production download: the exact immutable artifact URL, file size, SHA-256, upstream license notices and Android/iOS runtime compatibility still need to be pinned and verified. See the [model card](https://huggingface.co/litert-community/Qwen3-0.6B-int4).

Android's catalogue pins the exact immutable artifact metadata. The file is verified at install time, but runtime compatibility and inference quality remain unproven. Do not use an unpinned `main`-branch download URL or an invented checksum.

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

1. Build a narrow Android runtime bridge in a separate Kotlin 2.3.0 build with a Java-only public API, keeping newer Kotlin metadata behind the binary boundary; keep the monorepo Kotlin 2.1.20 toolchain unchanged.
2. Test that bridge with the installed checksum-verified model on a physical Android phone: initialize, stream a response, cancel, unload, reload, and repeat offline.
3. Only after that test passes, connect the bridge to the production LocalInferenceEngine contract and chat lifecycle.
4. Resolve iOS LiteRT-LM package compatibility, add a reviewed CDN redirect allowlist and model catalogue, and run the same acceptance test on a physical iPhone.
5. Integrate the bounded memory-context builder before generation. Keep model tool proposals as untrusted data for the native policy layer; automatic tool execution remains disabled.
6. Add adapter tests for malformed requests, missing/corrupt models, cancellation, concurrency, unload during generation, and runtime errors.
7. Benchmark representative devices for memory pressure, load time, time-to-first-token, generation speed, thermal behavior, battery use, and language quality.


## Download resume validation hardening

The Android and iOS resumable downloaders now validate the complete HTTP `Content-Range` tuple before appending resumed bytes:

- Returned range start must equal the existing partial-file length.
- Returned range end must equal the final expected byte offset.
- Declared representation size must equal the catalogue's exact expected model size.
- A malformed, truncated or mismatched range is rejected before any response bytes are appended.

The existing full-file size and SHA-256 checks remain mandatory before a model can be promoted into installed storage. This does not replace device testing of redirect behavior, interruption recovery, storage exhaustion and atomic promotion.


## Current integration boundary and next milestone

The local conversation store, semantic-memory store and manager screens, per-memory personalization controls, lexical memory-context builder, generation-request builder, and request validator are implemented in the native app layers. The request builder is ready to supply a bounded, user-approved memory context to a local runtime adapter; it is not connected to chat generation yet because no production runtime is available.

The LiteRT-LM spikes now map Iris system/user/assistant/tool history and generation options, validate bounded requests, and send the final user turn once after prior history. Both expose model load/unload, runtime status, generation streaming, cancellation, and tool-call proposals as data with automatic execution disabled. The Android spike serializes lifecycle and generation operations; the iOS actor refuses model replacement or unload while a conversation is active. CI run #25 successfully compiled the isolated Android spike and passed the iOS Swift package tests. They remain proof-of-concept adapters rather than direct implementations of the production interface: retrieved memory context is not yet wired in, app-background behavior is not proven, and physical-device behavior is untested. A direct typed dependency is still incompatible with the production Kotlin 2.1.20 compiler because LiteRT-LM exposes newer Kotlin metadata. The reflection-only runtime packaging and Engine class-initialization probe passed, but a Java-only AAR boundary and real model inference still need verification.

### Required order before production integration

1. Keep the isolated Android spike on Kotlin 2.3.0. The production Kotlin 2.1.20 reflection-only app can package the runtime and initialize its Engine class, but model loading and inference remain unverified. Next build a separately compiled runtime AAR with a Java-only public facade; do not upgrade the whole monorepo toolchain.
2. On both platforms, run the same smoke test against a locally supplied, checksum-verified model: initialize, generate a streamed response, cancel an active response, unload, reload, and repeat offline. Use a physical device for performance conclusions.
3. Reconcile each isolated spike with the production provider-neutral LocalInferenceEngine contract, call the production GenerationRequestValidator before native inference, and align lifecycle/error semantics and streaming events across platforms.
4. Integrate the native memory-generation request builder immediately before adapter generation. Verify that only matching memories with personalization enabled are included, that user/assistant history remains intact, and that no memory is written into logs.
5. Add adapter-level tests for malformed and oversized requests, empty or missing models, cancellation, concurrent generation attempts, unload during generation, corrupt model files, and runtime errors. Keep Android and iOS behavior aligned.
6. Only after both platform adapters pass, pin the exact model artifact metadata and connect the existing model manager to real load/unload state. Never add a hosted inference fallback.

The deterministic tool policy and reminder flows already exist as separate native components. A LiteRT-LM adapter must return tool-call proposals as untrusted data to that policy layer; it must not register automatic tool execution.