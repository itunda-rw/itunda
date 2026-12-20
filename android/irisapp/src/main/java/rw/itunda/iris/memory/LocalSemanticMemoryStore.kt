package rw.itunda.iris.memory

import android.content.Context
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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

data class SavedMemory(
    val id: String = UUID.randomUUID().toString(),
    val category: String,
    val content: String,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = createdAtEpochMillis,
    val useForPersonalization: Boolean = true,
)

object SemanticMemoryRules {
    val categories = setOf("profile", "preference", "goal", "relationship", "other")

    fun validate(memory: SavedMemory) {
        require(memory.id.isNotBlank() && memory.id.length <= 80) { "Invalid memory ID." }
        require(memory.category in categories) { "Choose a supported memory category." }
        require(memory.content.trim().isNotEmpty() && memory.content.length <= 500) {
            "Memory must contain 1–500 characters."
        }
        require(memory.createdAtEpochMillis > 0 && memory.updatedAtEpochMillis >= memory.createdAtEpochMillis) {
            "Invalid memory timestamps."
        }
    }
}

/** Separate encrypted file and key: only explicit user save/edit/delete actions call this store. */
class LocalSemanticMemoryStore private constructor(
    private val file: File,
    private val keyProvider: (Boolean) -> SecretKey,
    private val writer: AtomicConversationFileWriter,
) {
    constructor(context: Context) : this(
        File(context.filesDir, "private/semantic-memories.enc"),
        { createIfMissing -> SemanticMemoryKeyProvider.get(createIfMissing) },
        AtomicConversationFileWriter { target, bytes ->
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

    internal constructor(file: File, keyProvider: (Boolean) -> SecretKey, writer: AtomicConversationFileWriter, testOnly: Unit) :
        this(file, keyProvider, writer)

    @Synchronized fun list(): List<SavedMemory> {
        if (!file.exists()) return emptyList()
        val bytes = file.readBytes()
        require(bytes.size > MAGIC.size + NONCE_SIZE + TAG_SIZE && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Encrypted semantic memory file is invalid."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(false), GCMParameterSpec(128, bytes.copyOfRange(MAGIC.size, MAGIC.size + NONCE_SIZE)))
        cipher.updateAAD(MAGIC)
        val plain = cipher.doFinal(bytes.copyOfRange(MAGIC.size + NONCE_SIZE, bytes.size))
        val array = JSONArray(String(plain, StandardCharsets.UTF_8))
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                add(SavedMemory(
                    id = item.getString("id"),
                    category = item.getString("category"),
                    content = item.getString("content"),
                    createdAtEpochMillis = item.getLong("createdAt"),
                    updatedAtEpochMillis = item.getLong("updatedAt"),
                    useForPersonalization = item.optBoolean("useForPersonalization", true),
                ).also(SemanticMemoryRules::validate))
            }
        }
    }

    @Synchronized fun save(memory: SavedMemory): List<SavedMemory> {
        SemanticMemoryRules.validate(memory)
        val updated = (list().filterNot { it.id == memory.id } + memory).sortedByDescending { it.updatedAtEpochMillis }
        write(updated)
        return updated
    }

    @Synchronized fun delete(id: String): List<SavedMemory> {
        require(id.isNotBlank()) { "Memory ID is required." }
        val updated = list().filterNot { it.id == id }
        write(updated)
        return updated
    }

    @Synchronized fun clear() {
        if (file.exists() && !file.delete()) error("Could not delete saved memories.")
    }

    private fun write(memories: List<SavedMemory>) {
        val array = JSONArray()
        memories.forEach { memory ->
            array.put(JSONObject()
                .put("id", memory.id)
                .put("category", memory.category)
                .put("content", memory.content)
                .put("createdAt", memory.createdAtEpochMillis)
                .put("updatedAt", memory.updatedAtEpochMillis)
                .put("useForPersonalization", memory.useForPersonalization))
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider(true))
        cipher.updateAAD(MAGIC)
        val encrypted = cipher.doFinal(array.toString().toByteArray(StandardCharsets.UTF_8))
        val output = ByteBuffer.allocate(MAGIC.size + cipher.iv.size + encrypted.size)
            .put(MAGIC).put(cipher.iv).put(encrypted).array()
        writer.write(file, output)
    }

    private companion object {
        val MAGIC = byteArrayOf(0x49, 0x52, 0x4D, 0x45, 0x01)
        const val NONCE_SIZE = 12
        const val TAG_SIZE = 16
    }
}

private object SemanticMemoryKeyProvider {
    private const val KEY_ALIAS = "iris.semantic.memories.v1"

    fun get(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!createIfMissing) error("Semantic memory encryption key is missing.")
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
