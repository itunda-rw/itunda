package rw.itunda.iris.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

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


class LocalReminderSchedulerTest {
    private val future = PreparedReminder("Call home", "2099-01-01T00:00:00Z")

    @Test fun refusesSchedulingWithoutPermission() {
        val backend = FakeReminderBackend().apply { permission = false }
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            LocalReminderScheduler(backend, Unit).schedule(future, true)
        }
        assertTrue(backend.scheduled.isEmpty())
        assertTrue(backend.saved.isEmpty())
    }

    @Test fun doesNotInstallAlarmWhenInitialPersistenceFails() {
        val backend = FakeReminderBackend().apply { failSave = true }
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            LocalReminderScheduler(backend, Unit).schedule(future, true)
        }
        assertTrue(backend.scheduled.isEmpty())
        assertTrue(backend.saved.isEmpty())
    }

    @Test fun rollsBackSavedRecordWhenAlarmInstallationFails() {
        val backend = FakeReminderBackend().apply { failScheduling = true }
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            LocalReminderScheduler(backend, Unit).schedule(future, true)
        }
        assertTrue(backend.saved.isEmpty())
        assertEquals(1, backend.removeCalls)
    }

    @Test fun cancellationRemovesRecordBeforeCancellingAlarm() {
        val backend = FakeReminderBackend()
        val id = backend.addExisting()
        LocalReminderScheduler(backend, Unit).cancel(id)
        assertTrue(backend.saved.isEmpty())
        assertEquals(listOf(id), backend.cancelled)
    }

    @Test fun failedRecordRemovalDoesNotCancelExistingAlarm() {
        val backend = FakeReminderBackend().apply { failRemove = true }
        val id = backend.addExisting()
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            LocalReminderScheduler(backend, Unit).cancel(id)
        }
        assertTrue(backend.cancelled.isEmpty())
        assertTrue(backend.saved.containsKey(id))
    }

    @Test fun rescheduleInstallsReplacementBeforeRemovingOldAlarm() {
        val backend = FakeReminderBackend()
        val oldId = backend.addExisting()
        val newId = LocalReminderScheduler(backend, Unit).reschedule(oldId, future, true)
        assertTrue(newId != oldId)
        assertTrue(backend.saved.containsKey(newId))
        assertTrue(!backend.saved.containsKey(oldId))
        assertEquals(listOf(newId, oldId), backend.operationOrder)
    }

    @Test fun failedReplacementAlarmLeavesOldReminderAndAlarmIntact() {
        val backend = FakeReminderBackend().apply { failScheduling = true }
        val oldId = backend.addExisting()
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            LocalReminderScheduler(backend, Unit).reschedule(oldId, future, true)
        }
        assertTrue(backend.saved.containsKey(oldId))
        assertTrue(backend.cancelled.isEmpty())
    }

    @Test fun failedReplacementPersistenceKeepsOldReminderAndCancelsNewAlarm() {
        val backend = FakeReminderBackend().apply { failReplace = true }
        val oldId = backend.addExisting()
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            LocalReminderScheduler(backend, Unit).reschedule(oldId, future, true)
        }
        assertTrue(backend.saved.containsKey(oldId))
        assertEquals(1, backend.cancelled.size)
        assertTrue(!backend.saved.containsKey(backend.cancelled.single()))
    }

    private class FakeReminderBackend : ReminderSchedulerBackend {
        var permission = true
        var failSave = false
        var failRemove = false
        var failReplace = false
        var failScheduling = false
        val saved = linkedMapOf<UUID, ReminderRecord>()
        val scheduled = mutableListOf<UUID>()
        val cancelled = mutableListOf<UUID>()
        val operationOrder = mutableListOf<UUID>()
        var removeCalls = 0

        override fun hasNotificationPermission() = permission
        override fun records() = saved.values.toList()
        override fun save(record: ReminderRecord): Boolean {
            if (failSave) return false
            saved[record.id] = record
            return true
        }
        override fun replace(oldId: UUID, replacement: ReminderRecord): Boolean {
            if (failReplace || oldId !in saved) return false
            saved.remove(oldId)
            saved[replacement.id] = replacement
            return true
        }
        override fun remove(id: UUID): Boolean {
            removeCalls++
            if (failRemove) return false
            saved.remove(id)
            return true
        }
        override fun schedule(record: ReminderRecord) {
            operationOrder.add(record.id)
            if (failScheduling) error("simulated alarm failure")
            scheduled.add(record.id)
        }
        override fun cancel(id: UUID) {
            cancelled.add(id)
            operationOrder.add(id)
        }
        fun addExisting(): UUID {
            val id = UUID.randomUUID()
            saved[id] = ReminderRecord(id, "Existing", 4_070_908_800_000L)
            return id
        }
    }
}
