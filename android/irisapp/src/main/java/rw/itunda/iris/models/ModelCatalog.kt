package rw.itunda.iris.models

/**
 * Model metadata is intentionally separate from downloadable model files.
 * Only entries with a reviewed HTTPS source, license and published SHA-256
 * may be offered for installation. No unverified model URLs are shipped.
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
)

interface ModelCatalog {
    fun availableModels(): List<ModelDescriptor>
}

class EmptyModelCatalog : ModelCatalog {
    override fun availableModels(): List<ModelDescriptor> = emptyList()
}
