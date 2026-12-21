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

Both platforms have native chat and model-management screens. Android now automatically prepares its on-device AI files on first launch; users do not need to open a model manager or start a separate model download. Setup progress is presented as Iris setup, interrupted downloads resume on a later launch, and the downloaded file is checked against its exact size and published SHA-256 before installation. The model is stored in app-private storage and fetched from a pinned Apache-2.0 Hugging Face release over approved HTTPS hosts. This is a first-launch setup step rather than an operating-system package-install step; the app must remain open during the download. iOS model download/setup parity is not implemented yet.

The production inference adapters are still unavailable on both platforms. Installing the model file does not yet make chat generation functional; LiteRT-LM remains an isolated proof of concept because Android compiler/runtime compatibility and real model inference have not passed device tests. Iris does not fabricate assistant replies or fall back to a hosted model. Encrypted local conversation history is connected to both chat screens.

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
