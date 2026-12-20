package rw.itunda.iris.ai

/**
 * Iris-owned boundary for on-device language-model inference.
 *
 * Implementations must execute inference on this device. This contract deliberately
 * contains no HTTP client, account, or remote-model concept. Every concrete adapter must
 * call GenerationRequestValidator.validate before passing data to a native runtime.
 */
interface LocalInferenceEngine {
    suspend fun getStatus(): RuntimeStatus
    suspend fun load(modelId: String)
    suspend fun unload()
    suspend fun generate(
        request: GenerationRequest,
        onEvent: (GenerationEvent) -> Unit,
    )
    fun cancelActiveGeneration()
}

data class RuntimeStatus(
    val state: RuntimeState,
    val loadedModelId: String? = null,
    val detail: String? = null,
)

enum class RuntimeState {
    NOT_CONFIGURED,
    MODEL_NOT_INSTALLED,
    READY,
    LOADING,
    GENERATING,
    FAILED,
}

data class ConversationMessage(
    val role: MessageRole,
    val content: String,
)

enum class MessageRole {
    SYSTEM,
    USER,
    ASSISTANT,
    TOOL,
}

data class GenerationRequest(
    val messages: List<ConversationMessage>,
    val options: GenerationOptions = GenerationOptions(),
)

data class GenerationOptions(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val maxOutputTokens: Int = 512,
)

sealed interface GenerationEvent {
    data class TextDelta(val text: String) : GenerationEvent
    data class ToolCall(val id: String, val name: String, val argumentsJson: String) : GenerationEvent
    data object Completed : GenerationEvent
}

class LocalInferenceException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
