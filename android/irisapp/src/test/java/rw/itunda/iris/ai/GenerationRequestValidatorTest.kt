package rw.itunda.iris.ai

import org.junit.Assert.assertThrows
import org.junit.Test

class GenerationRequestValidatorTest {
    @Test fun acceptsBoundedRequest() {
        GenerationRequestValidator.validate(
            GenerationRequest(listOf(ConversationMessage(MessageRole.USER, "Hello Iris")))
        )
    }

    @Test fun rejectsEmptyBlankAndOversizedRequests() {
        assertThrows(IllegalArgumentException::class.java) {
            GenerationRequestValidator.validate(GenerationRequest(emptyList()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            GenerationRequestValidator.validate(GenerationRequest(listOf(ConversationMessage(MessageRole.USER, "  "))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            GenerationRequestValidator.validate(GenerationRequest(listOf(ConversationMessage(MessageRole.USER, "x".repeat(16_001)))))
        }
    }

    @Test fun rejectsUnsafeGenerationOptions() {
        val message = listOf(ConversationMessage(MessageRole.USER, "Hello"))
        assertThrows(IllegalArgumentException::class.java) {
            GenerationRequestValidator.validate(GenerationRequest(message, GenerationOptions(temperature = Float.NaN)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            GenerationRequestValidator.validate(GenerationRequest(message, GenerationOptions(topP = 1.1f)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            GenerationRequestValidator.validate(GenerationRequest(message, GenerationOptions(maxOutputTokens = 2_049)))
        }
    }
}
