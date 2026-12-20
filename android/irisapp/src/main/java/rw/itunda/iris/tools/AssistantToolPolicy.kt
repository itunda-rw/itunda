package rw.itunda.iris.tools

import java.time.Instant

/** Validates model-proposed actions. It never executes an OS action. */
object AssistantToolPolicy {
    const val CREATE_REMINDER = "reminder.create"
    private const val MAX_TITLE_LENGTH = 120

    fun evaluate(request: AssistantToolRequest): ToolEvaluation {
        if (request.name != CREATE_REMINDER) {
            return ToolEvaluation.Denied("This tool is not available.")
        }
        if (request.arguments.keys != setOf("title", "dueAt")) {
            return ToolEvaluation.Denied("The reminder request has missing or unsupported fields.")
        }
        val title = request.arguments["title"]?.trim().orEmpty()
        if (title.isBlank() || title.length > MAX_TITLE_LENGTH) {
            return ToolEvaluation.Denied("A reminder title must contain 1–120 characters.")
        }
        val dueAt = request.arguments["dueAt"]?.let {
            runCatching { Instant.parse(it) }.getOrNull()
        } ?: return ToolEvaluation.Denied("The reminder time must be a valid ISO-8601 UTC timestamp.")
        if (!dueAt.isAfter(Instant.now())) {
            return ToolEvaluation.Denied("A reminder must be scheduled in the future.")
        }
        return ToolEvaluation.RequiresConfirmation(
            PreparedReminder(title = title, dueAt = dueAt.toString())
        )
    }
}

data class AssistantToolRequest(val name: String, val arguments: Map<String, String>)

sealed interface ToolEvaluation {
    data class Denied(val reason: String) : ToolEvaluation
    data class RequiresConfirmation(val action: PreparedReminder) : ToolEvaluation
}

data class PreparedReminder(val title: String, val dueAt: String)
