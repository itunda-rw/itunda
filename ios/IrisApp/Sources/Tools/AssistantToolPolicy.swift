import Foundation

/// Validates model-proposed actions. It never executes an OS action.
enum AssistantToolPolicy {
    static let createReminder = "reminder.create"
    private static let maximumTitleLength = 120

    static func evaluate(_ request: AssistantToolRequest, now: Date = Date()) -> ToolEvaluation {
        guard request.name == createReminder else {
            return .denied("This tool is not available.")
        }
        guard Set(request.arguments.keys) == Set(["title", "dueAt"]),
              let rawTitle = request.arguments["title"],
              let rawDueAt = request.arguments["dueAt"] else {
            return .denied("The reminder request has missing or unsupported fields.")
        }
        let title = rawTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty, title.count <= maximumTitleLength else {
            return .denied("A reminder title must contain 1–120 characters.")
        }
        let formatter = ISO8601DateFormatter()
        guard let dueAt = formatter.date(from: rawDueAt), dueAt > now else {
            return .denied("The reminder time must be a future ISO-8601 timestamp.")
        }
        return .requiresConfirmation(PreparedReminder(title: title, dueAt: dueAt))
    }
}

struct AssistantToolRequest: Sendable {
    let name: String
    let arguments: [String: String]
}

struct PreparedReminder: Sendable {
    let title: String
    let dueAt: Date
}

enum ToolEvaluation: Sendable {
    case denied(String)
    case requiresConfirmation(PreparedReminder)
}
