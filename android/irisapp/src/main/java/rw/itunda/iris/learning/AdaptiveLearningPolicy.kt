package rw.itunda.iris.learning

/**
 * A proposed learning item. This is a policy boundary, not a persistence layer:
 * callers must not treat a candidate as trusted knowledge until it is reviewed.
 */
data class LearningSubmission(
    val content: String,
    val scope: LearningScope,
    val sourceReference: String,
    val confidence: Float,
    val corroboratingSourceCount: Int = 1,
    val contributorProfileId: String? = null,
    val hasExplicitStorageConsent: Boolean = false,
)

enum class LearningScope {
    GENERAL_KNOWLEDGE,
    PERSONAL_INFORMATION,
}

enum class LearningDecision {
    QUEUE_GENERAL_CANDIDATE,
    QUEUE_PRIVATE_MEMORY_CANDIDATE,
    REJECT,
}

data class LearningEvaluation(
    val decision: LearningDecision,
    val reason: String,
    /** Personal candidates must remain isolated to this profile. */
    val privateProfileId: String? = null,
)

/**
 * Governs what may enter Luna's future learning/review pipeline.
 *
 * General contributions can come from any participant, including anonymous users.
 * Personal information is never generalized or shared across profiles.
 * This policy never authorizes automatic model-weight or adapter updates.
 */
object AdaptiveLearningPolicy {
    const val MIN_GENERAL_CONFIDENCE = 0.65f
    const val MIN_CORROBORATING_SOURCES = 2
    const val MAX_CONTENT_CHARACTERS = 2_000

    fun evaluate(submission: LearningSubmission): LearningEvaluation {
        val content = submission.content.trim()
        if (content.isEmpty() || content.length > MAX_CONTENT_CHARACTERS) {
            return reject("Learning content must contain 1–$MAX_CONTENT_CHARACTERS characters.")
        }
        if (submission.sourceReference.isBlank() || submission.sourceReference.length > 300) {
            return reject("A traceable source reference is required.")
        }
        if (!submission.confidence.isFinite() || submission.confidence !in 0f..1f) {
            return reject("Confidence must be between 0 and 1.")
        }
        if (submission.corroboratingSourceCount < 1) {
            return reject("At least one source is required.")
        }

        return when (submission.scope) {
            LearningScope.GENERAL_KNOWLEDGE -> {
                if (submission.confidence < MIN_GENERAL_CONFIDENCE) {
                    reject("The claim is too uncertain to enter the general knowledge review queue.")
                } else if (submission.corroboratingSourceCount < MIN_CORROBORATING_SOURCES) {
                    reject("General knowledge needs at least two independent supporting sources.")
                } else {
                    LearningEvaluation(
                        LearningDecision.QUEUE_GENERAL_CANDIDATE,
                        "Eligible for review as a general knowledge candidate; not yet trusted or learned.",
                    )
                }
            }

            LearningScope.PERSONAL_INFORMATION -> {
                val profileId = submission.contributorProfileId?.trim().orEmpty()
                if (!submission.hasExplicitStorageConsent) {
                    reject("Explicit consent is required before storing personal information.")
                } else if (profileId.isBlank() || profileId.length > 128) {
                    reject("A verified, isolated person profile is required for private memory.")
                } else {
                    LearningEvaluation(
                        LearningDecision.QUEUE_PRIVATE_MEMORY_CANDIDATE,
                        "Eligible only for this person's private memory; never share or generalize it.",
                        privateProfileId = profileId,
                    )
                }
            }
        }
    }

    /** Permanent model changes are always blocked until an owner explicitly approves them. */
    fun mayApplyModelUpdate(ownerApproved: Boolean): Boolean = ownerApproved

    private fun reject(reason: String) = LearningEvaluation(LearningDecision.REJECT, reason)
}
