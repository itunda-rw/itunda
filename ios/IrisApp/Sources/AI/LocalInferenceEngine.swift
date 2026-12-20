import Foundation

/// Iris-owned boundary for on-device language-model inference.
/// Implementations run inference on this device; this contract has no remote-model path.
/// Every concrete adapter must call GenerationRequestValidator.validate before native inference.
protocol LocalInferenceEngine: Sendable {
    func status() async -> RuntimeStatus
    func load(modelID: String) async throws
    func unload() async
    func generate(_ request: GenerationRequest) -> AsyncThrowingStream<GenerationEvent, Error>
    func cancelActiveGeneration() async
}

struct RuntimeStatus: Sendable {
    let state: RuntimeState
    let loadedModelID: String?
    let detail: String?

    init(state: RuntimeState, loadedModelID: String? = nil, detail: String? = nil) {
        self.state = state
        self.loadedModelID = loadedModelID
        self.detail = detail
    }
}

enum RuntimeState: String, Sendable {
    case notConfigured
    case modelNotInstalled
    case ready
    case loading
    case generating
    case failed
}

struct ConversationMessage: Sendable {
    let role: MessageRole
    let content: String
}

enum MessageRole: String, Sendable {
    case system
    case user
    case assistant
    case tool
}

struct GenerationRequest: Sendable {
    let messages: [ConversationMessage]
    let options: GenerationOptions

    init(messages: [ConversationMessage], options: GenerationOptions = GenerationOptions()) {
        self.messages = messages
        self.options = options
    }
}

struct GenerationOptions: Sendable {
    let temperature: Float
    let topP: Float
    let maxOutputTokens: Int

    init(temperature: Float = 0.7, topP: Float = 0.9, maxOutputTokens: Int = 512) {
        self.temperature = temperature
        self.topP = topP
        self.maxOutputTokens = maxOutputTokens
    }
}

enum GenerationEvent: Sendable {
    case textDelta(String)
    case toolCall(id: String, name: String, argumentsJSON: String)
    case completed
}

enum LocalInferenceError: LocalizedError {
    case unavailable(String)

    var errorDescription: String? {
        switch self {
        case .unavailable(let message): return message
        }
    }
}
