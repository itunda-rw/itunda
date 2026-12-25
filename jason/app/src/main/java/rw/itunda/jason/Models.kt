package rw.itunda.jason

/** Open-weight models (Apache-2.0) published in LiteRT-LM format. */
data class Model(val id: String, val title: String, val note: String, val file: String, val url: String, val approxBytes: Long)

val MODELS = listOf(
    Model(
        "gemma4-e2b", "Gemma 4 E2B", "The brain. 2.6 GB.",
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        2_590_000_000L,
    ),
    Model(
        "gemma4-e4b", "Gemma 4 E4B", "Smarter and much heavier. 3.7 GB, wants 12 GB of memory.",
        "gemma-4-E4B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
        3_660_000_000L,
    ),
)

private const val SENSE_VOICE =
    "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main"

/** The speech-to-text model (SenseVoice, English and Korean among others) and its word list. */
val EARS = listOf(
    Model("ears-model", "Ears", "", "sense-voice.int8.onnx", "$SENSE_VOICE/model.int8.onnx", 239_000_000L),
    Model("ears-tokens", "Ears word list", "", "sense-voice-tokens.txt", "$SENSE_VOICE/tokens.txt", 316_000L),
)
