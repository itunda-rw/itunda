package rw.itunda.iris.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rw.itunda.iris.memory.SavedMemory

class LocalMemoryGenerationRequestBuilderTest {
    @Test fun addsRelevantMemoryToSystemMessageWithoutChangingConversationMessages() {
        val conversation = listOf(
            ConversationMessage(MessageRole.USER, "Help me practice Japanese speaking")
        )
        val memories = listOf(
            SavedMemory(category = "goal", content = "Learning Japanese speaking"),
            SavedMemory(category = "profile", content = "Lives in Korea"),
        )
        val request = LocalMemoryGenerationRequestBuilder.build(conversation, memories)
        assertEquals(2, request.messages.size)
        assertEquals(MessageRole.SYSTEM, request.messages.first().role)
        assertTrue(request.messages.first().content.contains("Learning Japanese speaking"))
        assertEquals(conversation, request.messages.drop(1))
    }

    @Test fun preservesExistingSystemMessageAndOmitsIrrelevantMemories() {
        val conversation = listOf(
            ConversationMessage(MessageRole.SYSTEM, "Be concise."),
            ConversationMessage(MessageRole.USER, "Weather tomorrow"),
        )
        val memories = listOf(SavedMemory(category = "goal", content = "Learn Japanese"))
        val request = LocalMemoryGenerationRequestBuilder.build(conversation, memories)
        assertEquals(2, request.messages.size)
        assertEquals("Be concise.", request.messages.first().content)
        assertEquals(conversation, request.messages)
    }
}
