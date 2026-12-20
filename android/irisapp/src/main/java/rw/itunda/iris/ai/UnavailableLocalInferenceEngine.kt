package rw.itunda.iris.ai

/**
 * Safe initial implementation until a real on-device runtime is selected and integrated.
 * It never falls back to a hosted model or sends conversation content over the network.
 */
class UnavailableLocalInferenceEngine : LocalInferenceEngine {
    override suspend fun getStatus() = RuntimeStatus(
        state = RuntimeState.NOT_CONFIGURED,
        detail = "No on-device inference runtime is installed.",
    )

    override suspend fun load(modelId: String) {
        throw LocalInferenceException("Local AI is not configured yet.")
    }

    override suspend fun unload() = Unit

    override suspend fun generate(
        request: GenerationRequest,
        onEvent: (GenerationEvent) -> Unit,
    ) {
        throw LocalInferenceException("Local AI is not configured yet.")
    }

    override fun cancelActiveGeneration() = Unit
}
