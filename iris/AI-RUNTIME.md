# Iris local AI runtime contract

This is the first implementation boundary for local inference on Android and iOS. Runtime selection is tracked separately in [RUNTIME-EVALUATION.md](RUNTIME-EVALUATION.md).

## What exists now

- Native Kotlin and Swift contracts for runtime status, model load/unload, generation requests, streaming text, structured tool-call events, completion and cancellation.
- An explicit unavailable implementation on each platform. The app reports that local AI is not configured; it does not simulate a response or silently use a cloud model.
- Conversation messages are plain in-memory values at this stage. Persistent conversation storage is a separate milestone.

## Runtime selection is intentionally open

No inference engine or model has been selected. Before integrating one, benchmark candidate runtimes and quantized models on representative Android and iPhone hardware for memory pressure, load time, time-to-first-token, generation speed, thermal behavior, battery use, language quality and structured tool-call reliability.

## Security and execution rules

1. Model inference must remain on-device.
2. Never add a hosted LLM fallback.
3. A model-produced tool call is untrusted data. A separate native tool router must validate the tool name, schema, arguments, permissions, connectivity and confirmation requirements before execution.
4. Tool-call JSON is represented as a string at this boundary; it is not executable code and must be parsed and validated by the router.
5. Cancellation must stop active generation and release runtime resources where supported.
6. Do not persist prompts, responses or memory in logs by default.

## Next implementation steps

1. Select and benchmark a native-compatible inference runtime.
2. Implement Android and iOS adapters behind these interfaces.
3. Add model installation, integrity verification, compatibility checks and storage management.
4. Add encrypted local conversation storage and user-controlled memory.
5. Add the deterministic tool registry and permission/confirmation gates.
