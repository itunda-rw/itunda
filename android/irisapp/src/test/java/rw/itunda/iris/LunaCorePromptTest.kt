package rw.itunda.iris

import org.junit.Assert.assertTrue
import org.junit.Test

class LunaCorePromptTest {
    @Test fun definesOriginalBilingualStrategicIdentity() {
        val prompt = LunaCorePrompt.SYSTEM.normalized()
        assertTrue(prompt.contains("You are Luna"))
        assertTrue(prompt.contains("English and Korean"))
        assertTrue(prompt.contains("Understand the intent"))
        assertTrue(prompt.contains("For complex requests"))
        assertTrue(prompt.contains("Use only capabilities and tools actually made available"))
    }

    @Test fun protectsPrivacyAndOwnerApprovalBoundaries() {
        val prompt = LunaCorePrompt.SYSTEM.normalized()
        assertTrue(prompt.contains("Never reveal one person's private memory to another person"))
        assertTrue(prompt.contains("Permanent model changes require owner approval"))
        assertTrue(prompt.contains("must not silently fall back to a cloud model"))
        assertTrue(prompt.contains("Do not claim human feelings"))
    }

    private fun String.normalized(): String = replace(Regex("\\s+"), " ")
}
