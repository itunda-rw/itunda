package rw.itunda.iris.runtimeadapter

import kotlinx.coroutines.runBlocking
import rw.itunda.iris.runtimebridge.LiteRtRuntimeBridge
import rw.itunda.iris.spike.LiteRtLmSpike

/** Kotlin 2.3 implementation behind the Kotlin-metadata-free Java contract. */
class RuntimeAdapter : LiteRtRuntimeBridge.Runtime {
    private val runtime = LiteRtLmSpike()

    override fun loadBlocking(modelPath: String) {
        runBlocking { runtime.load(modelPath) }
    }

    override fun statusName(): String = runtime.status().state.name

    override fun generateBlocking(prompt: String, listener: LiteRtRuntimeBridge.TextListener) {
        try {
            runBlocking {
                runtime.generate(
                    LiteRtLmSpike.Request(
                        messages = listOf(LiteRtLmSpike.InputMessage(LiteRtLmSpike.Role.USER, prompt)),
                        options = LiteRtLmSpike.SamplingOptions(
                            temperature = 0.7f, topP = 0.9f, maxOutputTokens = 128,
                        ),
                    ),
                ) { event ->
                    when (event) {
                        is LiteRtLmSpike.Event.TextDelta -> listener.onText(event.text)
                        is LiteRtLmSpike.Event.Completed -> listener.onComplete()
                        is LiteRtLmSpike.Event.ToolCall -> Unit
                    }
                }
            }
        } catch (error: Throwable) {
            listener.onError(error.message ?: error.javaClass.simpleName)
        }
    }

    override fun cancelBlocking() { runBlocking { runtime.cancelActiveGeneration() } }
    override fun unloadBlocking() { runBlocking { runtime.unload() } }
}
