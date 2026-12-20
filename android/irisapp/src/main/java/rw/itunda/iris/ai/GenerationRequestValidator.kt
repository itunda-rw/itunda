package rw.itunda.iris.ai

/** Defensive bounds applied before a request reaches a native model runtime. */
object GenerationRequestValidator {
    const val MAX_MESSAGES = 64
    const val MAX_MESSAGE_CHARACTERS = 16_000
    const val MAX_TOTAL_CHARACTERS = 64_000
    const val MAX_OUTPUT_TOKENS = 2_048

    fun validate(request: GenerationRequest) {
        require(request.messages.isNotEmpty()) { "A generation request must contain messages." }
        require(request.messages.size <= MAX_MESSAGES) { "A generation request contains too many messages." }
        require(request.options.temperature.isFinite() && request.options.temperature in 0f..2f) {
            "Temperature must be between 0 and 2."
        }
        require(request.options.topP.isFinite() && request.options.topP in 0f..1f) {
            "Top-p must be between 0 and 1."
        }
        require(request.options.maxOutputTokens in 1..MAX_OUTPUT_TOKENS) {
            "Output token limit must be between 1 and $MAX_OUTPUT_TOKENS."
        }
        var total = 0
        request.messages.forEach { message ->
            require(message.content.isNotBlank()) { "Messages cannot be blank." }
            require(message.content.length <= MAX_MESSAGE_CHARACTERS) {
                "A message exceeds the $MAX_MESSAGE_CHARACTERS character limit."
            }
            total += message.content.length
            require(total <= MAX_TOTAL_CHARACTERS) {
                "The conversation exceeds the $MAX_TOTAL_CHARACTERS character limit."
            }
        }
    }
}
