import Foundation

/// Safe initial implementation until an actual on-device runtime is selected.
/// It never falls back to a hosted model or transmits conversation content.
struct UnavailableLocalInferenceEngine: LocalInferenceEngine {
    func status() async -> RuntimeStatus {
        RuntimeStatus(
            state: .notConfigured,
            detail: "No on-device inference runtime is installed."
        )
    }

    func load(modelID: String) async throws {
        throw LocalInferenceError.unavailable("Local AI is not configured yet.")
    }

    func unload() async {}

    func generate(_ request: GenerationRequest) -> AsyncThrowingStream<GenerationEvent, Error> {
        AsyncThrowingStream { continuation in
            continuation.finish(throwing: LocalInferenceError.unavailable("Local AI is not configured yet."))
        }
    }

    func cancelActiveGeneration() async {}
}
