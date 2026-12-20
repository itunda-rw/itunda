# Iris local AI runtime contract

This is the app-facing boundary for on-device inference on Android and iOS. Runtime selection is tracked in [RUNTIME-EVALUATION.md](RUNTIME-EVALUATION.md).

## What exists now

- Native Kotlin and Swift contracts for runtime status, model load/unload, generation requests, streaming text, structured tool-call events, completion and cancellation.
- Explicit unavailable implementations. The chat UI never simulates an AI response or silently uses a hosted model.
- First native chat interfaces on Android and iOS.
- A model catalogue contract and local model-storage helpers on both platforms.
- Storage helpers inspect free space, verify expected file size and SHA-256, and promote a verified temporary model into app-private storage.
- The model catalogues are empty by design. No model download URL, license, compatibility profile or checksum has been approved yet.

## Runtime selection

LiteRT-LM 0.21.0 is the first isolated integration candidate. See [runtime spikes](spikes/README.md). The spikes are separate from the production app projects. Neither dependency has been verified by a build or physical-device test yet.

## Security and execution rules

1. Model inference must remain on-device.
2. Never add a hosted LLM fallback.
3. A model-produced tool call is untrusted data. A separate native tool router must validate tool name, schema, arguments, permissions, connectivity and confirmation requirements before execution.
4. Tool-call JSON is represented as data; it is not executable code.
5. Cancellation must stop active generation and release runtime resources where supported.
6. Do not persist prompts, responses or memory in logs by default.
7. Never install a model unless its source, license, expected size, SHA-256 and device compatibility have been reviewed.
8. Verify a completed model file before atomically promoting it to the installed-model location.
9. Never overwrite or delete a currently loaded model until the runtime has unloaded it.

## Remaining implementation steps

1. Verify the isolated runtime spikes with reproducible Android and iOS builds.
2. Select a small, properly licensed model and publish its reviewed metadata and checksum.
3. Implement resumable download with free-space checks, cancellation, retry and checksum verification.
4. Connect the model manager to the production inference adapters.
5. Add encrypted local conversation storage and user-controlled memory.
6. Add the deterministic tool registry and permission/confirmation gates.
7. Benchmark representative physical devices for memory pressure, load time, time-to-first-token, generation speed, thermal behavior, battery use, language quality and tool-call reliability.
