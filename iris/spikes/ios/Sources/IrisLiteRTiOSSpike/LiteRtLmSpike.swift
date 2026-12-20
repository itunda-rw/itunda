import Foundation
import LiteRTLM

/// Isolated iOS spike. The caller supplies a local model URL.
public actor LiteRtLmSpike {
    private var engine: Engine?
    private var conversation: Conversation?

    public init() {}

    public func load(modelURL: URL) async throws {
        guard modelURL.isFileURL,
              FileManager.default.fileExists(atPath: modelURL.path) else {
            throw CocoaError(.fileNoSuchFile)
        }

        let config = try EngineConfig(modelPath: modelURL.path, backend: .cpu())
        let nextEngine = Engine(engineConfig: config)
        try await nextEngine.initialize()

        let nextConversation = try await nextEngine.createConversation(
            with: ConversationConfig(
                tools: [],
                automaticToolCalling: false
            )
        )
        engine = nextEngine
        conversation = nextConversation
    }

    public func streamReply(
        to prompt: String,
        onText: @Sendable @escaping (String) -> Void
    ) async throws {
        guard let conversation else { throw CocoaError(.notReady) }
        for try await chunk in conversation.sendMessageStream(
            Message(prompt),
            maxOutputTokens: 256
        ) {
            if !chunk.text.isEmpty { onText(chunk.text) }
        }
    }

    public func cancel() async throws {
        try await conversation?.cancel()
    }
}
