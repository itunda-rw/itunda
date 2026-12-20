package rw.itunda.iris.spike

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Isolated spike. Caller supplies an installed local model path. */
class LiteRtLmSpike {
    fun streamLocalReply(modelPath: String, prompt: String): Flow<String> = flow {
        require(modelPath.isNotBlank()) { "A local model path is required." }
        require(prompt.isNotBlank()) { "Prompt must not be empty." }

        val config = EngineConfig(modelPath = modelPath, backend = Backend.CPU())
        Engine(config).use { engine ->
            engine.initialize()
            val conversationConfig = ConversationConfig(
                systemInstruction = Contents.of(
                    "You are Iris, a private personal assistant. Answer clearly and safely."
                ),
            )
            engine.createConversation(conversationConfig).use { conversation ->
                conversation.sendMessageStream(prompt).collect { chunk ->
                    emit(chunk.toString())
                }
            }
        }
    }
}
