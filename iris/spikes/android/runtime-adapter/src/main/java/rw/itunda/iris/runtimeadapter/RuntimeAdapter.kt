package rw.itunda.iris.runtimeadapter

import kotlinx.coroutines.runBlocking
import rw.itunda.iris.spike.LiteRtLmSpike

/**
 * Kotlin 2.3 implementation behind the Java-only AAR facade.
 * Calls are intentionally synchronous at this boundary; production callers
 * must dispatch them off the main thread.
 */
internal class RuntimeAdapter {
    private val runtime = LiteRtLmSpike()

    fun loadBlocking(modelPath: String) {
        runBlocking { runtime.load(modelPath) }
    }

    fun statusName(): String = runtime.status().state.name

    fun generateBlocking(prompt: String, listener: IrisRuntime.TextListener) {
        try {
            runBlocking {
                runtime.generate(
                    LiteRtLmSpike.Request(
                        messages = listOf(
                            LiteRtLmSpike.InputMessage(LiteRtLmSpike.Role.USER, prompt)
                        ),
                        options = LiteRtLmSpike.SamplingOptions(
                            temperature = 0.7f,
                            topP = 0.9f,
                            maxOutputTokens = 128,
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

    fun cancelBlocking() {
        runBlocking { runtime.cancelActiveGeneration() }
    }

    fun unloadBlocking() {
        runBlocking { runtime.unload() }
    }
}
