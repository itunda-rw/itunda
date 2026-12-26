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
)
