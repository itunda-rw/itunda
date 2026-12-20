package rw.itunda.iris.ai

import rw.itunda.iris.memory.LocalMemoryContextBuilder
import rw.itunda.iris.memory.SavedMemory

/** Adds only relevant, user-approved local memories to the request sent to an on-device engine. */
object LocalMemoryGenerationRequestBuilder {
    fun build(
        conversation: List<ConversationMessage>,
        savedMemories: List<SavedMemory>,
        options: GenerationOptions = GenerationOptions(),
    ): GenerationRequest {
        val latestUserQuery = conversation.lastOrNull { it.role == MessageRole.USER }?.content
        val memoryContext = latestUserQuery?.let {
            LocalMemoryContextBuilder.build(it, savedMemories)
        } ?: return GenerationRequest(conversation, options)

        val systemMessage = ConversationMessage(
            role = MessageRole.SYSTEM,
            content = memoryContext,
        )
        val existingSystemIndex = conversation.indexOfFirst { it.role == MessageRole.SYSTEM }
        val messages = conversation.toMutableList()
        if (existingSystemIndex >= 0) {
            val existing = messages[existingSystemIndex]
            messages[existingSystemIndex] = existing.copy(content = existing.content + "\n\n" + memoryContext)
        } else {
            messages.add(0, systemMessage)
        }
        return GenerationRequest(messages, options)
    }
}
