import Foundation

/// Adds only relevant, user-approved local memories to the request sent to an on-device engine.
enum LocalMemoryGenerationRequestBuilder {
    static func build(
        conversation: [ConversationMessage],
        savedMemories: [SavedMemory],
        options: GenerationOptions = GenerationOptions()
    ) -> GenerationRequest {
        guard
            let latestUserQuery = conversation.last(where: { $0.role == .user })?.content,
            let memoryContext = LocalMemoryContextBuilder.build(query: latestUserQuery, memories: savedMemories)
        else {
            return GenerationRequest(messages: conversation, options: options)
        }

        var messages = conversation
        if let systemIndex = messages.firstIndex(where: { $0.role == .system }) {
            let existing = messages[systemIndex]
            messages[systemIndex] = ConversationMessage(
                role: .system,
                content: existing.content + "\n\n" + memoryContext
            )
        } else {
            messages.insert(ConversationMessage(role: .system, content: memoryContext), at: 0)
        }
        return GenerationRequest(messages: messages, options: options)
    }
}
