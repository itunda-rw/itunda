import Foundation

/// Defensive bounds applied before a request reaches a native model runtime.
enum GenerationRequestValidator {
    static let maxMessages = 64
    static let maxMessageCharacters = 16_000
    static let maxTotalCharacters = 64_000
    static let maxOutputTokens = 2_048

    static func validate(_ request: GenerationRequest) throws {
        guard !request.messages.isEmpty else { throw ValidationError.emptyRequest }
        guard request.messages.count <= maxMessages else { throw ValidationError.tooManyMessages }
        guard request.options.temperature.isFinite, (0...2).contains(request.options.temperature) else {
            throw ValidationError.invalidTemperature
        }
        guard request.options.topP.isFinite, (0...1).contains(request.options.topP) else {
            throw ValidationError.invalidTopP
        }
        guard (1...maxOutputTokens).contains(request.options.maxOutputTokens) else {
            throw ValidationError.invalidOutputLimit
        }
        var total = 0
        for message in request.messages {
            guard !message.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                throw ValidationError.blankMessage
            }
            guard message.content.utf16.count <= maxMessageCharacters else {
                throw ValidationError.messageTooLarge
            }
            total += message.content.utf16.count
            guard total <= maxTotalCharacters else { throw ValidationError.conversationTooLarge }
        }
    }

    enum ValidationError: LocalizedError {
        case emptyRequest, tooManyMessages, invalidTemperature, invalidTopP
        case invalidOutputLimit, blankMessage, messageTooLarge, conversationTooLarge

        var errorDescription: String? {
            switch self {
            case .emptyRequest: return "A generation request must contain messages."
            case .tooManyMessages: return "A generation request contains too many messages."
            case .invalidTemperature: return "Temperature must be between 0 and 2."
            case .invalidTopP: return "Top-p must be between 0 and 1."
            case .invalidOutputLimit: return "Output token limit must be between 1 and 2,048."
            case .blankMessage: return "Messages cannot be blank."
            case .messageTooLarge: return "A message exceeds the 16,000 character limit."
            case .conversationTooLarge: return "The conversation exceeds the 64,000 character limit."
            }
        }
    }
}
