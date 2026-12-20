# Iris — standalone Personal Assistant

Iris is an independent native Android and iOS application developed in this repository. It is not embedded in the Itunda consumer app and does not require an Itunda account or Itunda backend.

## Product constraints

- On-device model inference; no hosted LLM or cloud inference dependency.
- Conversations, personal memory and model state remain on the device.
- Core assistant behavior must work offline.
- Network access is used only for explicitly requested model downloads or external-data connectors (for example transit, maps, weather or web search).
- Android and iOS use native application layers: Kotlin/Jetpack Compose and Swift/SwiftUI.
- Itunda modules may be reused selectively after checking their transitive dependencies and backend coupling.

## Current status

The standalone app targets exist:

- Android: `:irisapp`, application ID `rw.itunda.iris`, minimum Android API 26.
- iOS: `IrisApp`, bundle ID `rw.itunda.iris`.

Both platforms have a first chat interface and a model-management entry point. The chat is deliberately honest: it reports that no local model is installed and never fabricates an answer or falls back to a cloud model.

Native local-inference contracts and unavailable implementations are present on both platforms. Model catalogue and storage foundations include disk-space inspection, partial-download storage, file-size checks, SHA-256 verification and verified installation. Native downloaders support HTTPS byte-range resume, cancellation/interruption preservation, progress reporting and explicit license acceptance. The catalogue remains empty until a specific artifact, source, license, compatibility profile, exact size and checksum have been reviewed. The downloader is not yet connected to the visible model-management screen or production inference runtime.

See [AI-RUNTIME.md](AI-RUNTIME.md), [RUNTIME-EVALUATION.md](RUNTIME-EVALUATION.md) and [spikes/README.md](spikes/README.md).

## Planned Iris-owned subsystems

- **AI runtime:** local model loading, inference, cancellation and streaming.
- **Model manager:** reviewed model catalogue, download/resume, integrity checks, compatibility, storage and deletion.
- **Memory:** encrypted local conversation database, user-controlled memories and retrieval.
- **Assistant runtime:** conversation orchestration, tool schemas and deterministic validation.
- **Device adapters:** OS-authorized calendar, reminders, contacts, calls, notifications and speech.
- **External connectors:** optional direct provider requests with minimal data disclosure and freshness labels.

## Architecture rule

Iris must not depend on the Itunda consumer application, its authentication/session lifecycle, or its backend APIs. Shared modules are allowed only when they remain independently usable and do not silently introduce those dependencies.
