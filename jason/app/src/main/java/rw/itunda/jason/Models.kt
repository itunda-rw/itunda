package rw.itunda.jason

/** Open-weight models (Apache-2.0) published in LiteRT-LM format. */
data class Model(val id: String, val title: String, val note: String, val file: String, val url: String, val approxBytes: Long, val tryGpu: Boolean = true)

val MODELS = listOf(
    Model(
        "gemma4-e2b", "Gemma 4 E2B", "Recommended. Smarter, better with tools. 2.6 GB, needs a recent phone (8 GB RAM is comfortable).",
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        2_590_000_000L,
    ),
    Model(
        "qwen35-08b", "Qwen3.5 0.8B", "The small brain. 965 MB.",
        "Qwen3.5-0.8B_int8.litertlm",
        "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_int8.litertlm",
        965_000_000L,
        // Its publisher measured about a minute and several gigabytes to start on a graphics chip.
        tryGpu = false,
    ),
    Model(
        "qwen3-06b-q4", "Qwen3 0.6B", "Small and light. 343 MB, noticeably less capable.",
        "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        343_000_000L,
    ),
)

private const val SENSE_VOICE =
    "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main"

/** The speech-to-text model (SenseVoice, English and Korean among others) and its word list. */
val EARS = listOf(
    Model("ears-model", "Ears", "", "sense-voice.int8.onnx", "$SENSE_VOICE/model.int8.onnx", 239_000_000L),
    Model("ears-tokens", "Ears word list", "", "sense-voice-tokens.txt", "$SENSE_VOICE/tokens.txt", 316_000L),
)
