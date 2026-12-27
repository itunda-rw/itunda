package rw.itunda.iris.learning

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class LearningCandidateStatus { PENDING_REVIEW, APPROVED, REJECTED }

data class LearningCandidate(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val scope: LearningScope,
    val sourceReference: String,
    val confidence: Float,
    val corroboratingSourceCount: Int,
    val privateProfileId: String? = null,
    val status: LearningCandidateStatus = LearningCandidateStatus.PENDING_REVIEW,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val reviewedAtEpochMillis: Long? = null,
) {
    fun validate() {
        require(id.isNotBlank() && id.length <= 80)
        require(content.isNotBlank() && content.length <= AdaptiveLearningPolicy.MAX_CONTENT_CHARACTERS)
        require(sourceReference.isNotBlank() && sourceReference.length <= 300)
        require(confidence.isFinite() && confidence in 0f..1f)
        require(corroboratingSourceCount >= 1)
        require(createdAtEpochMillis > 0)
        require((scope == LearningScope.PERSONAL_INFORMATION) == !privateProfileId.isNullOrBlank())
        require(privateProfileId == null || privateProfileId.length <= 128)
        require((status == LearningCandidateStatus.PENDING_REVIEW) == (reviewedAtEpochMillis == null))
        require(reviewedAtEpochMillis == null || reviewedAtEpochMillis >= createdAtEpochMillis)
    }
}

/** Encrypted, device-local review queue. It never trains or changes model weights. */
class LocalLearningCandidateStore private constructor(
    private val file: File,
    private val keyProvider: (Boolean) -> SecretKey,
    private val writer: LearningCandidateFileWriter,
) {
    constructor(context: Context) : this(
        File(context.filesDir, "private/learning-candidates.enc"),
        { create -> LearningCandidateKeyProvider.get(create) },
        LearningCandidateFileWriter { target, bytes ->
            val temporary = File(target.parentFile, "${target.name}.tmp")
            try {
                temporary.writeBytes(bytes)
                java.nio.file.Files.move(temporary.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } catch (error: Exception) {
                temporary.delete()
                throw error
            }
        },
    ) { file.parentFile?.mkdirs() }

    internal constructor(file: File, keyProvider: (Boolean) -> SecretKey, writer: LearningCandidateFileWriter, testOnly: Unit) :
        this(file, keyProvider, writer)

    /** Policy is evaluated before persistence. Rejected submissions are never written. */
    @Synchronized fun submit(submission: LearningSubmission): LearningEvaluation {
        val evaluation = AdaptiveLearningPolicy.evaluate(submission)
        val candidateScope = when (evaluation.decision) {
            LearningDecision.QUEUE_GENERAL_CANDIDATE -> LearningScope.GENERAL_KNOWLEDGE
            LearningDecision.QUEUE_PRIVATE_MEMORY_CANDIDATE -> LearningScope.PERSONAL_INFORMATION
            LearningDecision.REJECT -> return evaluation
        }
        val candidate = LearningCandidate(
            content = submission.content.trim(),
            scope = candidateScope,
            sourceReference = submission.sourceReference.trim(),
            confidence = submission.confidence,
            corroboratingSourceCount = submission.corroboratingSourceCount,
            privateProfileId = evaluation.privateProfileId,
        )
        candidate.validate()
        write((readAll() + candidate))
        return evaluation
    }

    @Synchronized fun listGeneralCandidates(status: LearningCandidateStatus? = null): List<LearningCandidate> =
        readAll().filter { it.scope == LearningScope.GENERAL_KNOWLEDGE && (status == null || it.status == status) }
            .sortedByDescending { it.createdAtEpochMillis }

    /** Private candidates are only returned when the caller supplies the exact owning profile. */
    @Synchronized fun listPrivateCandidates(profileId: String, status: LearningCandidateStatus? = null): List<LearningCandidate> {
        require(profileId.isNotBlank() && profileId.length <= 128)
        return readAll().filter {
            it.scope == LearningScope.PERSONAL_INFORMATION && it.privateProfileId == profileId &&
                (status == null || it.status == status)
        }.sortedByDescending { it.createdAtEpochMillis }
    }

    /** Review is a one-way transition from pending; approved content still needs a separate consumer. */
    @Synchronized fun review(id: String, approved: Boolean, reviewedAtEpochMillis: Long = System.currentTimeMillis()): List<LearningCandidate> {
        require(id.isNotBlank())
        require(reviewedAtEpochMillis > 0)
        val all = readAll()
        val current = all.firstOrNull { it.id == id } ?: error("Learning candidate not found.")
        check(current.status == LearningCandidateStatus.PENDING_REVIEW) { "Learning candidate has already been reviewed." }
        require(reviewedAtEpochMillis >= current.createdAtEpochMillis)
        val updated = current.copy(
            status = if (approved) LearningCandidateStatus.APPROVED else LearningCandidateStatus.REJECTED,
            reviewedAtEpochMillis = reviewedAtEpochMillis,
        )
        updated.validate()
        write(all.map { if (it.id == id) updated else it })
        return if (updated.scope == LearningScope.GENERAL_KNOWLEDGE) {
            listGeneralCandidates()
        } else {
            listPrivateCandidates(updated.privateProfileId!!)
        }
    }

    @Synchronized fun delete(id: String) {
        require(id.isNotBlank())
        write(readAll().filterNot { it.id == id })
    }

    @Synchronized fun clear() {
        if (file.exists() && !file.delete()) error("Could not delete learning candidates.")
    }

    private fun readAll(): List<LearningCandidate> {
        if (!file.exists()) return emptyList()
        val bytes = file.readBytes()
        require(bytes.size > MAGIC.size + NONCE_SIZE + TAG_SIZE && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Encrypted learning candidate store is invalid."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(false), GCMParameterSpec(128, bytes.copyOfRange(MAGIC.size, MAGIC.size + NONCE_SIZE)))
        cipher.updateAAD(MAGIC)
        val plain = cipher.doFinal(bytes.copyOfRange(MAGIC.size + NONCE_SIZE, bytes.size))
        val array = JSONArray(String(plain, StandardCharsets.UTF_8))
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                add(LearningCandidate(
                    id = item.getString("id"),
                    content = item.getString("content"),
                    scope = LearningScope.valueOf(item.getString("scope")),
                    sourceReference = item.getString("sourceReference"),
                    confidence = item.getDouble("confidence").toFloat(),
                    corroboratingSourceCount = item.getInt("sourceCount"),
                    privateProfileId = if (item.isNull("privateProfileId")) null else item.getString("privateProfileId"),
                    status = LearningCandidateStatus.valueOf(item.getString("status")),
                    createdAtEpochMillis = item.getLong("createdAt"),
                    reviewedAtEpochMillis = if (item.isNull("reviewedAt")) null else item.getLong("reviewedAt"),
                ).also(LearningCandidate::validate))
            }
        }
    }

    private fun write(candidates: List<LearningCandidate>) {
        candidates.forEach(LearningCandidate::validate)
        val array = JSONArray()
        candidates.forEach { c ->
            array.put(JSONObject()
                .put("id", c.id).put("content", c.content).put("scope", c.scope.name)
                .put("sourceReference", c.sourceReference).put("confidence", c.confidence.toDouble())
                .put("sourceCount", c.corroboratingSourceCount)
                .put("privateProfileId", c.privateProfileId)
                .put("status", c.status.name).put("createdAt", c.createdAtEpochMillis)
                .put("reviewedAt", c.reviewedAtEpochMillis))
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider(true))
        cipher.updateAAD(MAGIC)
        val encrypted = cipher.doFinal(array.toString().toByteArray(StandardCharsets.UTF_8))
        writer.write(file, ByteBuffer.allocate(MAGIC.size + cipher.iv.size + encrypted.size)
            .put(MAGIC).put(cipher.iv).put(encrypted).array())
    }

    private companion object {
        val MAGIC = byteArrayOf(0x4C, 0x55, 0x4E, 0x41, 0x01)
        const val NONCE_SIZE = 12
        const val TAG_SIZE = 16
    }
}

internal fun interface LearningCandidateFileWriter {
    fun write(target: File, bytes: ByteArray)
}

private object LearningCandidateKeyProvider {
    private const val KEY_ALIAS = "luna.learning.candidates.v1"
    fun get(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!createIfMissing) error("Learning candidate encryption key is missing.")
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }
}
