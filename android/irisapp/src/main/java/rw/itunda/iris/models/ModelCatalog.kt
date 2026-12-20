package rw.itunda.iris.models

/**
 * Model metadata is intentionally separate from downloadable model files.
 * Only entries with a reviewed HTTPS source and a published SHA-256 may be
 * offered for installation. No unverified model URLs are shipped in Iris.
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
)

interface ModelCatalog {
    fun availableModels(): List<ModelDescriptor>
}

class EmptyModelCatalog : ModelCatalog {
    override fun availableModels(): List<ModelDescriptor> = emptyList()
}
