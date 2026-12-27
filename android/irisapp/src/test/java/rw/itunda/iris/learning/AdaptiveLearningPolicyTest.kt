package rw.itunda.iris.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLearningPolicyTest {
    private fun general(
        confidence: Float = 0.9f,
        sources: Int = 2,
    ) = LearningSubmission(
        content = "A general knowledge claim",
        scope = LearningScope.GENERAL_KNOWLEDGE,
        sourceReference = "source:public-reference",
        confidence = confidence,
        corroboratingSourceCount = sources,
    )

    @Test fun acceptsWellSupportedGeneralCandidatesFromAnyContributor() {
        val result = AdaptiveLearningPolicy.evaluate(general())
        assertEquals(LearningDecision.QUEUE_GENERAL_CANDIDATE, result.decision)
        assertEquals(null, result.privateProfileId)
    }

    @Test fun rejectsWeakOrUncorroboratedGeneralClaims() {
        assertEquals(
            LearningDecision.REJECT,
            AdaptiveLearningPolicy.evaluate(general(confidence = 0.4f)).decision,
        )
        assertEquals(
            LearningDecision.REJECT,
            AdaptiveLearningPolicy.evaluate(general(sources = 1)).decision,
        )
    }

    @Test fun personalInformationRequiresConsentAndAnIsolatedProfile() {
        val withoutConsent = LearningSubmission(
            content = "A personal preference",
            scope = LearningScope.PERSONAL_INFORMATION,
            sourceReference = "conversation:local",
            confidence = 1f,
            contributorProfileId = "person-a",
            hasExplicitStorageConsent = false,
        )
        assertEquals(LearningDecision.REJECT, AdaptiveLearningPolicy.evaluate(withoutConsent).decision)

        val noProfile = withoutConsent.copy(hasExplicitStorageConsent = true, contributorProfileId = null)
        assertEquals(LearningDecision.REJECT, AdaptiveLearningPolicy.evaluate(noProfile).decision)

        val allowed = AdaptiveLearningPolicy.evaluate(
            noProfile.copy(contributorProfileId = "person-a"),
        )
        assertEquals(LearningDecision.QUEUE_PRIVATE_MEMORY_CANDIDATE, allowed.decision)
        assertEquals("person-a", allowed.privateProfileId)
    }

    @Test fun rejectsMalformedOrUntraceableSubmissions() {
        assertEquals(
            LearningDecision.REJECT,
            AdaptiveLearningPolicy.evaluate(general().copy(content = " ")).decision,
        )
        assertEquals(
            LearningDecision.REJECT,
            AdaptiveLearningPolicy.evaluate(general().copy(sourceReference = " ")).decision,
        )
        assertEquals(
            LearningDecision.REJECT,
            AdaptiveLearningPolicy.evaluate(general().copy(confidence = Float.NaN)).decision,
        )
    }

    @Test fun modelUpdatesAlwaysRequireOwnerApproval() {
        assertFalse(AdaptiveLearningPolicy.mayApplyModelUpdate(ownerApproved = false))
        assertTrue(AdaptiveLearningPolicy.mayApplyModelUpdate(ownerApproved = true))
    }
}
