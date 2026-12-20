package rw.itunda.iris.spike

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Contents
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Isolated runtime adapter. The caller supplies a checksum-verified app-private model path. */
class LiteRtLmSpike {
    enum class Role { SYSTEM, USER, ASSISTANT, TOOL }
    enum class State { MODEL_NOT_INSTALLED, LOADING, READY, GENERATING, FAILED }

    data class InputMessage(val role: Role, val text: String)
    data class SamplingOptions(
        val temperature: Float = 0.7f,
        val topP: Float = 0.9f,
        val maxOutputTokens: Int = 512,
    )
    data class Request(val messages: List<InputMessage>, val options: SamplingOptions = SamplingOptions())
    data class Status(val state: State, val modelPath: String? = null, val detail: String? = null)

    sealed interface Event {
        data class TextDelta(val text: String) : Event
        data class ToolCall(val id: String, val name: String, val argumentsJson: String) : Event
        data object Completed : Event
    }

    private val lifecycleMutex = Mutex()
    private var engine: Engine? = null
    @Volatile private var activeConversation: Conversation? = null
    @Volatile private var currentStatus = Status(State.MODEL_NOT_INSTALLED)
    @Volatile private var loadedPath: String? = null

    fun status(): Status = currentStatus

    suspend fun load(modelPath: String) = lifecycleMutex.withLock { withContext(Dispatchers.IO) {
        check(activeConversation == null) { "Cannot replace a model during generation." }
        require(modelPath.isNotBlank()) { "A local model path is required." }
        val file = File(modelPath)
        require(file.isFile && file.canRead()) { "The local model file is missing or unreadable." }

        currentStatus = Status(State.LOADING, modelPath)
        try {
            engine?.close()
            engine = null
            val next = Engine(EngineConfig(modelPath = modelPath, backend = Backend.CPU()))
            next.initialize()
            engine = next
            loadedPath = modelPath
            currentStatus = Status(State.READY, modelPath)
        } catch (error: Throwable) {
            currentStatus = Status(State.FAILED, modelPath, error.message)
            throw error
        }
    } }

    suspend fun unload() = lifecycleMutex.withLock { withContext(Dispatchers.IO) {
        check(activeConversation == null) { "Cancel and finish generation before unloading." }
        val current = engine
        engine = null
        loadedPath = null
        try {
            current?.close()
            currentStatus = Status(State.MODEL_NOT_INSTALLED)
        } catch (error: Throwable) {
            currentStatus = Status(State.FAILED, detail = error.message)
            throw error
        }
    } }

    suspend fun generate(request: Request, onEvent: (Event) -> Unit) = lifecycleMutex.withLock { withContext(Dispatchers.IO) {
        validate(request)
        val currentEngine = checkNotNull(engine) { "No local model is loaded." }
        check(activeConversation == null) { "A generation is already active." }

        val history = request.messages.dropLast(1).map(::toRuntimeMessage)
        val config = ConversationConfig(
            initialMessages = history,
            samplerConfig = SamplerConfig(
                topK = 40,
                topP = request.options.topP.toDouble(),
                temperature = request.options.temperature.toDouble(),
            ),
            maxOutputToken = request.options.maxOutputTokens,
            automaticToolCalling = false,
        )
        val conversation = currentEngine.createConversation(config)
        activeConversation = conversation
        currentStatus = Status(State.GENERATING, loadedPath)

        try {
            conversation.sendMessageStream(Message.user(request.messages.last().text)).collect { chunk ->
                chunk.toolCalls.forEach { call ->
                    onEvent(Event.ToolCall(
                        id = UUID.randomUUID().toString(),
                        name = call.name,
                        argumentsJson = JSONObject(call.arguments).toString(),
                    ))
                }
                check(chunk.toolCalls.isEmpty()) {
                    "The model proposed tool calls; Iris policy must review them before execution."
                }
                val text = chunk.toString()
                if (text.isNotEmpty()) onEvent(Event.TextDelta(text))
            }
            onEvent(Event.Completed)
            currentStatus = Status(State.READY, loadedPath)
        } catch (cancelled: CancellationException) {
            runCatching { conversation.cancel() }
            throw cancelled
        } catch (error: Throwable) {
            currentStatus = Status(State.FAILED, loadedPath, error.message)
            throw error
        } finally {
            activeConversation = null
            runCatching { conversation.close() }
            if (currentStatus.state == State.GENERATING) {
                currentStatus = Status(State.READY, loadedPath)
            }
        }
    } }

    suspend fun cancelActiveGeneration() = withContext(Dispatchers.IO) {
        activeConversation?.cancel()
    }

    private fun toRuntimeMessage(message: InputMessage): Message = when (message.role) {
        Role.SYSTEM -> Message.system(message.text)
        Role.USER -> Message.user(message.text)
        Role.ASSISTANT -> Message.model(message.text)
        Role.TOOL -> Message.tool(Contents.of(message.text))
    }

    private fun validate(request: Request) {
        val messages = request.messages
        require(messages.isNotEmpty() && messages.size <= 64) {
            "A request must contain between 1 and 64 messages."
        }
        require(messages.last().role == Role.USER) { "The final message must be from the user." }
        require(messages.all { it.text.isNotBlank() && it.text.length <= 16_000 }) {
            "Messages must be non-blank and no longer than 16,000 UTF-16 code units."
        }
        require(messages.sumOf { it.text.length } <= 64_000) {
            "The conversation exceeds 64,000 UTF-16 code units."
        }
        require(request.options.temperature.isFinite() && request.options.temperature in 0f..2f) {
            "Temperature must be finite and between 0 and 2."
        }
        require(request.options.topP.isFinite() && request.options.topP in 0f..1f) {
            "Top-p must be finite and between 0 and 1."
        }
        require(request.options.maxOutputTokens in 1..2_048) {
            "Output token limit must be between 1 and 2,048."
        }
    }
}
