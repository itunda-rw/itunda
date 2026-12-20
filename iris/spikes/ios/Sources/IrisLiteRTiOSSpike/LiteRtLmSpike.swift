import Foundation
import LiteRTLM

public enum SpikeMessageRole: String, Sendable {
    case system
    case user
    case assistant
    case tool
}

public struct SpikeConversationMessage: Sendable {
    public let role: SpikeMessageRole
    public let content: String

    public init(role: SpikeMessageRole, content: String) {
        self.role = role
        self.content = content
    }
}

public struct SpikeGenerationOptions: Sendable {
    public let temperature: Float
    public let topP: Float
    public let maxOutputTokens: Int

    public init(temperature: Float = 0.7, topP: Float = 0.9, maxOutputTokens: Int = 512) {
        self.temperature = temperature
        self.topP = topP
        self.maxOutputTokens = maxOutputTokens
    }
}

public struct SpikeToolCall: Sendable {
    public let id: String
    public let name: String
    public let argumentsJSON: String
}

public struct SpikeGenerationRequest: Sendable {
    public let messages: [SpikeConversationMessage]
    public let options: SpikeGenerationOptions

    public init(messages: [SpikeConversationMessage], options: SpikeGenerationOptions = .init()) {
        self.messages = messages
        self.options = options
    }
}

public enum SpikeRuntimeState: Sendable, Equatable {
    case modelNotInstalled
    case loading
    case ready
    case generating
    case failed
}

public struct SpikeRuntimeStatus: Sendable {
    public let state: SpikeRuntimeState
    public let modelPath: String?
    public let detail: String?
}

public enum LiteRtLmSpikeError: LocalizedError {
    case modelFileMissing
    case runtimeUnavailable
    case invalidRequest(String)

    public var errorDescription: String? {
        switch self {
        case .modelFileMissing:
            return "The local model file does not exist."
        case .runtimeUnavailable:
            return "No local model is loaded."
        case .invalidRequest(let reason):
            return reason
        }
    }
}

/// Isolated iOS spike. The caller supplies a verified model URL in app-private storage.
public actor LiteRtLmSpike {
    private var engine: Engine?
    private var conversation: Conversation?
    private var loadedModelPath: String?
    private var runtimeStatus = SpikeRuntimeStatus(state: .modelNotInstalled, modelPath: nil, detail: nil)

    public init() {}

    public func status() -> SpikeRuntimeStatus { runtimeStatus }

    public func load(modelURL: URL) async throws {
        guard modelURL.isFileURL,
              FileManager.default.fileExists(atPath: modelURL.path) else {
            throw LiteRtLmSpikeError.modelFileMissing
        }

        guard conversation == nil else {
            throw LiteRtLmSpikeError.invalidRequest("Cancel and finish generation before replacing the model.")
        }
        runtimeStatus = SpikeRuntimeStatus(state: .loading, modelPath: modelURL.path, detail: nil)
        do {
            let config = try EngineConfig(modelPath: modelURL.path, backend: .cpu())
            let nextEngine = Engine(engineConfig: config)
            try await nextEngine.initialize()
            engine = nextEngine
            loadedModelPath = modelURL.path
            runtimeStatus = SpikeRuntimeStatus(state: .ready, modelPath: modelURL.path, detail: nil)
        } catch {
            runtimeStatus = SpikeRuntimeStatus(state: .failed, modelPath: modelURL.path, detail: error.localizedDescription)
            throw error
        }
    }

    public func unload() throws {
        guard conversation == nil else {
            throw LiteRtLmSpikeError.invalidRequest("Cancel and finish generation before unloading the model.")
        }
        engine = nil
        loadedModelPath = nil
        runtimeStatus = SpikeRuntimeStatus(state: .modelNotInstalled, modelPath: nil, detail: nil)
    }

    public func streamReply(
        _ request: SpikeGenerationRequest,
        onText: @Sendable @escaping (String) -> Void,
        onToolCalls: @Sendable @escaping ([SpikeToolCall]) -> Void = { _ in }
    ) async throws {
        try Self.validate(request)
        guard let engine else { throw LiteRtLmSpikeError.runtimeUnavailable }

        // The last user turn is sent exactly once below; all earlier turns seed history.
        let history = request.messages.dropLast().map(Self.makeRuntimeMessage)
        let sampler = try SamplerConfig(
            topK: 40,
            topP: request.options.topP,
            temperature: request.options.temperature
        )
        let nextConversation = try await engine.createConversation(
            with: ConversationConfig(
                initialMessages: Array(history),
                tools: [],
                samplerConfig: sampler,
                automaticToolCalling: false
            )
        )
        conversation = nextConversation
        runtimeStatus = SpikeRuntimeStatus(state: .generating, modelPath: loadedModelPath, detail: nil)
        defer {
            nextConversation.close()
            conversation = nil
            if runtimeStatus.state == .generating {
                runtimeStatus = SpikeRuntimeStatus(state: .ready, modelPath: loadedModelPath, detail: nil)
            }
        }

        let lastMessage = request.messages[request.messages.count - 1]
        let userMessage = Message(lastMessage.content, role: .user)
        do {
            for try await chunk in nextConversation.sendMessageStream(
                userMessage,
                maxOutputTokens: request.options.maxOutputTokens
            ) {
            if !chunk.toolCalls.isEmpty {
                let proposals = try chunk.toolCalls.map { call -> SpikeToolCall in
                    let data = try JSONSerialization.data(withJSONObject: call.arguments, options: [.sortedKeys])
                    guard let argumentsJSON = String(data: data, encoding: .utf8) else {
                        throw LiteRtLmSpikeError.invalidRequest("A proposed tool call contained invalid arguments.")
                    }
                    return SpikeToolCall(id: call.id, name: call.name, argumentsJSON: argumentsJSON)
                }
                onToolCalls(proposals)
            }
                let text = chunk.toString
                if !text.isEmpty { onText(text) }
            }
        } catch {
            runtimeStatus = SpikeRuntimeStatus(state: .failed, modelPath: loadedModelPath, detail: error.localizedDescription)
            throw error
        }
    }

    public func cancel() throws {
        try conversation?.cancel()
    }

    static func runtimeRole(for role: SpikeMessageRole) -> Role {
        switch role {
        case .system: return .system
        case .user: return .user
        case .assistant: return .model
        case .tool: return .tool
        }
    }

    static func makeRuntimeMessage(_ message: SpikeConversationMessage) -> Message {
        Message(message.content, role: runtimeRole(for: message.role))
    }

    static func validate(_ request: SpikeGenerationRequest) throws {
        guard !request.messages.isEmpty, request.messages.count <= 64 else {
            throw LiteRtLmSpikeError.invalidRequest("A request must contain 1–64 messages.")
        }
        guard request.messages.last?.role == .user else {
            throw LiteRtLmSpikeError.invalidRequest("The final message must be a user message.")
        }
        guard request.options.temperature.isFinite,
              (0...2).contains(request.options.temperature) else {
            throw LiteRtLmSpikeError.invalidRequest("Temperature must be finite and between 0 and 2.")
        }
        guard request.options.topP.isFinite,
              (0...1).contains(request.options.topP) else {
            throw LiteRtLmSpikeError.invalidRequest("Top-p must be finite and between 0 and 1.")
        }
        guard (1...2_048).contains(request.options.maxOutputTokens) else {
            throw LiteRtLmSpikeError.invalidRequest("Output token limit must be between 1 and 2,048.")
        }

        var totalCharacters = 0
        for message in request.messages {
            let count = message.content.utf16.count
            guard !message.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                throw LiteRtLmSpikeError.invalidRequest("Messages cannot be blank.")
            }
            guard count <= 16_000 else {
                throw LiteRtLmSpikeError.invalidRequest("A message exceeds the 16,000 character limit.")
            }
            totalCharacters += count
            guard totalCharacters <= 64_000 else {
                throw LiteRtLmSpikeError.invalidRequest("The conversation exceeds the 64,000 character limit.")
            }
        }
    }
}
