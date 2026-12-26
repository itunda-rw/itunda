package rw.itunda.iris.learning

import java.io.File
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LocalLearningCandidateStoreTest {
    private val key = SecretKeySpec(ByteArray(32) { (it + 23).toByte() }, "AES")

    private fun store(file: File) = LocalLearningCandidateStore(
        file,
        { key },
        LearningCandidateFileWriter { target, bytes -> target.writeBytes(bytes) },
        Unit,
    )

    private fun general(content: String = "A verified general fact") = LearningSubmission(
        content = content,
        scope = LearningScope.GENERAL_KNOWLEDGE,
        sourceReference = "source:public-documents",
        confidence = 0.9f,
        corroboratingSourceCount = 2,
    )

    @Test fun onlyPolicyEligibleGeneralCandidatesArePersistedAndRemainPending() {
        val dir = Files.createTempDirectory("luna-learning").toFile()
        try {
            val file = File(dir, "candidates.enc")
            val candidateStore = store(file)
            val rejected = candidateStore.submit(general().copy(confidence = 0.2f))
            assertEquals(LearningDecision.REJECT, rejected.decision)
            assertTrue(candidateStore.listGeneralCandidates().isEmpty())

            val accepted = candidateStore.submit(general())
            assertEquals(LearningDecision.QUEUE_GENERAL_CANDIDATE, accepted.decision)
            val pending = candidateStore.listGeneralCandidates(LearningCandidateStatus.PENDING_REVIEW)
            assertEquals(1, pending.size)
            assertEquals("A verified general fact", pending.single().content)
            assertTrue(file.exists())
            assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("A verified general fact"))

            val reloaded = store(file)
            assertEquals(pending, reloaded.listGeneralCandidates())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun privateCandidatesAreVisibleOnlyToTheirExactProfile() {
        val dir = Files.createTempDirectory("luna-private-learning").toFile()
        try {
            val candidateStore = store(File(dir, "private.enc"))
            val submission = LearningSubmission(
                content = "Prefers a quiet study environment",
                scope = LearningScope.PERSONAL_INFORMATION,
                sourceReference = "conversation:explicit-save",
                confidence = 1f,
                contributorProfileId = "profile-a",
                hasExplicitStorageConsent = true,
            )
            assertEquals(LearningDecision.QUEUE_PRIVATE_MEMORY_CANDIDATE, candidateStore.submit(submission).decision)
            assertEquals(1, candidateStore.listPrivateCandidates("profile-a").size)
            assertTrue(candidateStore.listPrivateCandidates("profile-b").isEmpty())
            assertTrue(candidateStore.listGeneralCandidates().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun reviewIsOneWayAndRecordsReviewTime() {
        val dir = Files.createTempDirectory("luna-review").toFile()
        try {
            val candidateStore = store(File(dir, "review.enc"))
            candidateStore.submit(general())
            val pending = candidateStore.listGeneralCandidates().single()
            val reviewedAt = System.currentTimeMillis() + 2_000
            candidateStore.review(pending.id, approved = true, reviewedAtEpochMillis = reviewedAt)
            val approved = candidateStore.listGeneralCandidates(LearningCandidateStatus.APPROVED).single()
            assertEquals(reviewedAt, approved.reviewedAtEpochMillis)
            try {
                candidateStore.review(pending.id, approved = false, reviewedAtEpochMillis = reviewedAt + 1)
                fail("A reviewed candidate must not be reviewed again.")
            } catch (_: IllegalStateException) { }
            assertEquals(LearningCandidateStatus.APPROVED, candidateStore.listGeneralCandidates().single().status)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun clearAndDeleteRemoveOnlySelectedCandidates() {
        val dir = Files.createTempDirectory("luna-delete").toFile()
        try {
            val candidateStore = store(File(dir, "delete.enc"))
            candidateStore.submit(general("Fact one"))
            candidateStore.submit(general("Fact two"))
            val first = candidateStore.listGeneralCandidates().first()
            candidateStore.delete(first.id)
            assertEquals(1, candidateStore.listGeneralCandidates().size)
            candidateStore.clear()
            assertTrue(candidateStore.listGeneralCandidates().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
