package rw.itunda.iris.spike.bridge.internal

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import rw.itunda.iris.spike.LiteRtLmSpike
import rw.itunda.iris.spike.bridge.IrisRuntimeBridge
import rw.itunda.iris.spike.bridge.IrisRuntimeEventListener

/**
 * Kotlin implementation hidden behind the Java-only AAR API. Keep all LiteRT-LM
 * references and Kotlin metadata behind IrisRuntimeBridge.
 */
internal class LiteRtRuntimeBridge : IrisRuntimeBridge {
    private val runtime = LiteRtLmSpike()

    override fun statusJson(): String {
        val status = runtime.status()
        return JSONObject()
            .put("state", status.state.name)
            .put("modelPath", status.modelPath)
            .put("detail", status.detail)
            .toString()
    }

    override fun load(verifiedModelPath: String) {
        runBlocking { runtime.load(verifiedModelPath) }
    }

    override fun unload() {
        runBlocking { runtime.unload() }
    }

    override fun generate(requestJson: String, listener: IrisRuntimeEventListener) {
        val root = JSONObject(requestJson)
        val messagesJson = root.getJSONArray("messages")
        val messages = (0 until messagesJson.length()).map { index ->
            val item = messagesJson.getJSONObject(index)
            LiteRtLmSpike.InputMessage(
                role = LiteRtLmSpike.Role.valueOf(item.getString("role").uppercase()),
                text = item.getString("content"),
            )
        }
        val optionsJson = root.optJSONObject("options") ?: JSONObject()
        val options = LiteRtLmSpike.SamplingOptions(
            temperature = optionsJson.optDouble("temperature", 0.7).toFloat(),
            topP = optionsJson.optDouble("topP", 0.9).toFloat(),
            maxOutputTokens = optionsJson.optInt("maxOutputTokens", 512),
        )
        runBlocking {
            runtime.generate(LiteRtLmSpike.Request(messages, options)) { event ->
                val json = when (event) {
                    is LiteRtLmSpike.Event.TextDelta -> JSONObject()
                        .put("type", "text")
                        .put("text", event.text)
                    is LiteRtLmSpike.Event.ToolCall -> JSONObject()
                        .put("type", "tool_call")
                        .put("id", event.id)
                        .put("name", event.name)
                        .put("argumentsJson", event.argumentsJson)
                    LiteRtLmSpike.Event.Completed -> JSONObject().put("type", "completed")
                }
                listener.onEvent(json.toString())
            }
        }
    }

    override fun cancel() {
        runBlocking { runtime.cancelActiveGeneration() }
    }
}
