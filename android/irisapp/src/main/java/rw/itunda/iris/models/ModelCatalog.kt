package rw.itunda.iris.models

/**
 * Only immutable, reviewed artifacts belong in this catalogue. The expected SHA-256
 * is the upstream LFS SHA-256 for this exact file at this exact repository revision.
 */
data class ModelDescriptor(
    val id: String,
    val displayName: String,
    val description: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val minimumRamBytes: Long,
    val supportedLanguages: Set<String>,
    val sourceUrl: String,
    val sourceHost: String,
    val licenseUrl: String,
    val licenseName: String,
    val allowedRedirectHosts: Set<String> = setOf(sourceHost),
)

interface ModelCatalog {
    fun availableModels(): List<ModelDescriptor>
}

class IrisModelCatalog : ModelCatalog {
    override fun availableModels(): List<ModelDescriptor> = listOf(
        ModelDescriptor(
            id = "qwen3-0.6b-int4-nothink",
            displayName = "Luna Local AI · Qwen3 0.6B",
            description = "On-device multilingual chat model. Qwen3 includes Korean in its published 119-language coverage; Korean response quality must still be benchmarked on-device. Approximately 347 MB download; inference stays on this phone.",
            fileName = "qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
            sizeBytes = 347_251_840L,
            sha256 = "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139",
            minimumRamBytes = 2L * 1024 * 1024 * 1024,
            supportedLanguages = setOf("en", "ko", "zh"),
            sourceUrl = "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/6aa2daf8aba4aa456797fb8040b36a3948bcfda7/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
            sourceHost = "huggingface.co",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            licenseName = "Apache-2.0",
            allowedRedirectHosts = setOf(
                "huggingface.co",
                "hf.co",
                "cas-bridge.xethub.hf.co",
                "cdn-lfs.huggingface.co",
                "cdn-lfs-us-1.hf.co",
                "cdn-lfs-eu-1.hf.co",
                "us.aws.cdn.hf.co",
            ),
        ),
    )
}
