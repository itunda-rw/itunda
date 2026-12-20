package rw.itunda.iris.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantToolPolicyTest {
    @Test fun rejectsUnknownTools() {
        val result = AssistantToolPolicy.evaluate(AssistantToolRequest("payment.transfer", emptyMap()))
        assertTrue(result is ToolEvaluation.Denied)
    }

    @Test fun rejectsMissingOrExtraArguments() {
        assertTrue(AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "Call", "dueAt" to "2099-01-01T00:00:00Z", "amount" to "10"))
        ) is ToolEvaluation.Denied)
        assertTrue(AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "Call"))
        ) is ToolEvaluation.Denied)
    }

    @Test fun rejectsBlankAndOversizedTitles() {
        val future = "2099-01-01T00:00:00Z"
        assertTrue(AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "  ", "dueAt" to future))
        ) is ToolEvaluation.Denied)
        assertTrue(AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "x".repeat(121), "dueAt" to future))
        ) is ToolEvaluation.Denied)
    }

    @Test fun rejectsInvalidAndPastTimes() {
        assertTrue(AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "Call", "dueAt" to "tomorrow"))
        ) is ToolEvaluation.Denied)
        assertTrue(AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "Call", "dueAt" to "2000-01-01T00:00:00Z"))
        ) is ToolEvaluation.Denied)
    }

    @Test fun acceptsFutureReminderOnlyAsPreparedAction() {
        val result = AssistantToolPolicy.evaluate(
            AssistantToolRequest(AssistantToolPolicy.CREATE_REMINDER, mapOf("title" to "  Call home  ", "dueAt" to "2099-01-01T00:00:00Z"))
        )
        assertTrue(result is ToolEvaluation.RequiresConfirmation)
        assertEquals("Call home", (result as ToolEvaluation.RequiresConfirmation).action.title)
    }
}

class ReminderScheduleRulesTest {
    @Test fun requiresExplicitConfirmation() {
        val error = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            ReminderScheduleRules.validate(
                PreparedReminder("Call home", "2099-01-01T00:00:00Z"),
                false,
                1_700_000_000_000L,
            )
        }
        assertTrue(error.message!!.contains("confirmation"))
    }

    @Test fun rejectsBlankOrOversizedTitles() {
        for (title in listOf("  ", "x".repeat(121))) {
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                ReminderScheduleRules.validate(
                    PreparedReminder(title, "2099-01-01T00:00:00Z"),
                    true,
                    1_700_000_000_000L,
                )
            }
        }
    }

    @Test fun rejectsPastTimeAndReturnsFutureEpochMillis() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ReminderScheduleRules.validate(
                PreparedReminder("Call", "2000-01-01T00:00:00Z"),
                true,
                1_700_000_000_000L,
            )
        }
        assertEquals(
            4_070_908_800_000L,
            ReminderScheduleRules.validate(
                PreparedReminder("Call", "2099-01-01T00:00:00Z"),
                true,
                1_700_000_000_000L,
            ),
        )
    }
}
