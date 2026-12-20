package rw.itunda.iris.spike

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Minimal isolated spike. Caller supplies a verified, already-installed local model path. */
class LiteRtLmSpike {
    enum class Role { SYSTEM, USER, ASSISTANT, TOOL }

    data class InputMessage(
        val role: Role,
        val text: String,
    )

    data class SamplingOptions(
        val temperature: Float = 0.7f,
        val topP: Float = 0.9f,
        val maxOutputTokens: Int = 512,
    )

    fun streamLocalReply(
        modelPath: String,
        messages: List<InputMessage>,
        options: SamplingOptions = SamplingOptions(),
    ): Flow<String> = flow {
        require(modelPath.isNotBlank()) { "A local model path is required." }
        require(messages.isNotEmpty() && messages.size <= 64) {
            "A generation request must contain between 1 and 64 messages."
        }
        require(messages.last().role == Role.USER) {
            "The final conversation message must be from the user."
        }
        require(messages.all { it.text.isNotBlank() && it.text.length <= 16_000 }) {
            "Messages must be non-blank and no longer than 16,000 characters."
        }
        require(messages.sumOf { it.text.length } <= 64_000) {
            "The conversation exceeds the 64,000 character limit."
        }
        require(options.temperature.isFinite() && options.temperature in 0f..2f) {
            "Temperature must be between 0 and 2."
        }
        require(options.topP.isFinite() && options.topP in 0f..1f) {
            "Top-p must be between 0 and 1."
        }
        require(options.maxOutputTokens in 1..2_048) {
            "Output token limit must be between 1 and 2,048."
        }

        val initialMessages = messages.map { message ->
            when (message.role) {
                Role.SYSTEM -> Message.system(message.text)
                Role.USER -> Message.user(message.text)
                Role.ASSISTANT -> Message.model(message.text)
                Role.TOOL -> Message.tool(
                    com.google.ai.edge.litertlm.Contents.of(message.text)
                )
            }
        }

        val config = EngineConfig(modelPath = modelPath, backend = Backend.CPU())
        Engine(config).use { engine ->
            engine.initialize()
            val conversationConfig = ConversationConfig(
                initialMessages = initialMessages.dropLast(1),
                samplerConfig = SamplerConfig(
                    topK = 40,
                    topP = options.topP.toDouble(),
                    temperature = options.temperature.toDouble(),
                ),
                maxOutputToken = options.maxOutputTokens,
                // Tool calls must return to Iris for native policy checks; never execute here.
                automaticToolCalling = false,
            )
            engine.createConversation(conversationConfig).use { conversation ->
                conversation.sendMessageStream(Message.user(messages.last().text))
                    .collect { chunk ->
                        // LiteRT-LM's streaming Flow emits Message chunks. The final
                        // end-of-turn message is content-less and should not reach the UI.
                        check(chunk.toolCalls.isEmpty()) {
                            "The model proposed a tool call; route it through Iris policy."
                        }
                        val text = chunk.toString()
                        if (text.isNotEmpty()) emit(text)
                    }
            }
        }
    }
}
