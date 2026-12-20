# Iris — standalone Personal Assistant

Iris is an independent native Android and iOS application developed in this repository. It is not embedded in the Itunda consumer app and does not require an Itunda account or Itunda backend.

## Product constraints

- On-device model inference; no hosted LLM or cloud inference dependency.
- Conversations, personal memory and model state remain on the device.
- Core assistant behavior must work offline.
- Network access is introduced only for explicit external-data connectors (for example transit, maps, weather or web search).
- Android and iOS use native application layers: Kotlin/Jetpack Compose and Swift/SwiftUI.
- Itunda modules may be reused selectively after checking their transitive dependencies and backend coupling.

## Current status

The first standalone application targets are registered:

- Android: `:irisapp`, application ID `rw.itunda.iris`, minimum Android API 26.
- iOS: `IrisApp`, bundle ID `rw.itunda.iris`.

Both currently contain a minimal welcome screen and reuse the existing Itunda design system. The native local-inference contracts and explicit unavailable implementations are now present on both platforms. A real inference runtime/model, memory store, model manager, voice pipeline and validated tool execution layer are not implemented yet. See [AI-RUNTIME.md](AI-RUNTIME.md).

## Planned Iris-owned subsystems

- **AI runtime:** local model loading, inference, cancellation and streaming.
- **Model manager:** model catalogue, download/resume, integrity checks, storage and compatibility.
- **Memory:** local conversation database, user-controlled memories and retrieval.
- **Assistant runtime:** conversation orchestration, tool schemas and deterministic validation.
- **Device adapters:** OS-authorized calendar, reminders, contacts, calls, notifications and speech.
- **External connectors:** optional direct provider requests with minimal data disclosure and freshness labels.

## Architecture rule

Iris must not depend on the Itunda consumer application, its authentication/session lifecycle, or its backend APIs. Shared modules are allowed only when they remain independently usable and do not silently introduce those dependencies.
