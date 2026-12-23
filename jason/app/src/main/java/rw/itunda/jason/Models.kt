package rw.itunda.jason

/** Open-weight models (Apache-2.0) published in LiteRT-LM format. */
data class Model(val id: String, val title: String, val note: String, val file: String, val url: String, val approxBytes: Long)

val MODELS = listOf(
    Model(
        "gemma4-e2b", "Gemma 4 E2B", "Recommended. Smarter, better with tools. 2.6 GB, needs a recent phone (8 GB RAM is comfortable).",
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        2_590_000_000L,
    ),
    Model(
        "qwen3-06b-q4", "Qwen3 0.6B", "Small and light. 343 MB, noticeably less capable.",
        "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        343_000_000L,
    ),
)
