package rw.itunda.iris.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rw.itunda.iris.runtimebridge.LiteRtRuntimeBridge
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Production adapter for the LiteRT-LM runtime. All blocking JNI/runtime calls stay
 * on Dispatchers.IO; the Java-only bridge isolates the app's Kotlin 2.1 compiler
 * from the runtime adapter's newer Kotlin metadata.
 */
class LiteRtLocalInferenceEngine : LocalInferenceEngine {
    private val runtime: LiteRtRuntimeBridge.Runtime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LiteRtRuntimeBridge.createRuntime()
    }
    @Volatile private var loadedModelId: String? = null
    @Volatile private var loading = false
    @Volatile private var generating = false
    @Volatile private var cancelled = false

    override suspend fun getStatus(): RuntimeStatus = withContext(Dispatchers.IO) {
        when {
            loading -> RuntimeStatus(RuntimeState.LOADING, loadedModelId)
            generating -> RuntimeStatus(RuntimeState.GENERATING, loadedModelId)
            loadedModelId != null && runCatching { runtime.statusName() == "READY" }.getOrDefault(false) ->
                RuntimeStatus(RuntimeState.READY, loadedModelId)
            loadedModelId != null -> RuntimeStatus(RuntimeState.FAILED, loadedModelId, "The local runtime is not ready.")
            else -> RuntimeStatus(RuntimeState.MODEL_NOT_INSTALLED)
        }
    }

    override suspend fun load(modelId: String) = withContext(Dispatchers.IO) {
        require(modelId.isNotBlank()) { "A model identifier is required." }
        check(!generating) { "Wait for the current response to finish before loading a model." }
        loading = true
        try {
            val modelFile = File(modelId)
            require(modelFile.isFile && modelFile.canRead()) { "The verified local model file is unavailable." }
            runtime.loadBlocking(modelFile.absolutePath)
            check(runtime.statusName() == "READY") { "The local model did not become ready." }
            loadedModelId = modelId
        } catch (error: Throwable) {
            loadedModelId = null
            throw LocalInferenceException(error.message ?: "Could not load the on-device model.", error)
        } finally {
            loading = false
        }
    }

    override suspend fun unload() = withContext(Dispatchers.IO) {
        check(!generating) { "Cancel the active response before unloading the model." }
        if (loadedModelId != null) runtime.unloadBlocking()
        loadedModelId = null
    }

    override suspend fun generate(request: GenerationRequest, onEvent: (GenerationEvent) -> Unit) {
        GenerationRequestValidator.validate(request)
        check(loadedModelId != null) { "The on-device model is not loaded." }
        check(!generating) { "A response is already being generated." }
        cancelled = false
        generating = true
        val failure = AtomicReference<String?>(null)
        try {
            withContext(Dispatchers.IO) {
                val prompt = request.messages.joinToString("\n\n") { message ->
                    val role = when (message.role) {
                        MessageRole.SYSTEM -> "System"
                        MessageRole.USER -> "User"
                        MessageRole.ASSISTANT -> "Assistant"
                        MessageRole.TOOL -> "Tool"
                    }
                    "$role: ${message.content}"
                } + "\n\nAssistant:"
                runtime.generateBlocking(prompt, object : LiteRtRuntimeBridge.TextListener {
                    override fun onText(text: String) {
                        if (!cancelled && text.isNotEmpty()) onEvent(GenerationEvent.TextDelta(text))
                    }
                    override fun onComplete() = Unit
                    override fun onError(message: String) { failure.set(message) }
                })
            }
            failure.get()?.let { throw LocalInferenceException(it) }
            if (!cancelled) onEvent(GenerationEvent.Completed)
        } catch (cancel: CancellationException) {
            withContext(Dispatchers.IO) { runCatching { runtime.cancelBlocking() } }
            throw cancel
        } catch (error: Throwable) {
            throw if (error is LocalInferenceException) error
            else LocalInferenceException(error.message ?: "Local text generation failed.", error)
        } finally {
            generating = false
        }
    }

    override fun cancelActiveGeneration() {
        cancelled = true
        // The bridge's cancellation call is intentionally dispatched away from the UI.
        Thread { runCatching { runtime.cancelBlocking() } }.start()
    }
}
