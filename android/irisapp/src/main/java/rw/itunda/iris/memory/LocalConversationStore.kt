package rw.itunda.iris.memory

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredConversationMessage(val id: String, val role: String, val content: String, val createdAtEpochMillis: Long)

class LocalConversationStore private constructor(
    private val file: File,
    private val keyProvider: () -> SecretKey,
    private val keyProviderIsProduction: Boolean = false,
    private val fileWriter: AtomicConversationFileWriter = AtomicConversationFileWriter { target, bytes ->
        val temporary = File(target.parentFile, "${target.name}.tmp")
        try {
            temporary.writeBytes(bytes)
            java.nio.file.Files.move(temporary.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    },
) {
    constructor(context: Context) : this(
        File(context.filesDir, "private/conversations.enc"),
        { AndroidConversationKeyProvider.get(createIfMissing = true) },
        true,
    ) {
        file.parentFile?.mkdirs()
    }

    internal constructor(file: File, keyProvider: () -> SecretKey, testOnly: Unit) : this(file, keyProvider, false)

    internal constructor(file: File, keyProvider: () -> SecretKey, writer: AtomicConversationFileWriter, testOnly: Unit) :
        this(file, keyProvider, false, writer)

    @Synchronized fun load(): List<StoredConversationMessage> {
        if (!file.exists()) return emptyList()
        val bytes = file.readBytes()
        require(bytes.size > HEADER_SIZE + NONCE_SIZE + TAG_SIZE) { "Encrypted conversation store is invalid." }
        require(bytes.copyOfRange(0, HEADER_SIZE).contentEquals(MAGIC)) { "Unsupported conversation store format." }
        val nonce = bytes.copyOfRange(HEADER_SIZE, HEADER_SIZE + NONCE_SIZE)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, if (keyProviderIsProduction) AndroidConversationKeyProvider.get(createIfMissing = false) else keyProvider(), GCMParameterSpec(128, nonce))
        cipher.updateAAD(MAGIC)
        val plaintext = cipher.doFinal(bytes.copyOfRange(HEADER_SIZE + NONCE_SIZE, bytes.size))
        val array = JSONArray(String(plaintext, StandardCharsets.UTF_8))
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                add(StoredConversationMessage(item.getString("id"), item.getString("role"), item.getString("content"), item.getLong("createdAt")))
            }
        }
    }

    @Synchronized fun append(message: StoredConversationMessage): List<StoredConversationMessage> =
        (load() + message).also { replace(it) }

    @Synchronized fun replace(messages: List<StoredConversationMessage>) {
        val array = JSONArray()
        messages.forEach { m -> array.put(JSONObject().put("id", m.id).put("role", m.role).put("content", m.content).put("createdAt", m.createdAtEpochMillis)) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, if (keyProviderIsProduction) AndroidConversationKeyProvider.get(createIfMissing = true) else keyProvider())
        cipher.updateAAD(MAGIC)
        val encrypted = cipher.doFinal(array.toString().toByteArray(StandardCharsets.UTF_8))
        val output = ByteBuffer.allocate(HEADER_SIZE + cipher.iv.size + encrypted.size).put(MAGIC).put(cipher.iv).put(encrypted).array()
        fileWriter.write(file, output)
    }

    @Synchronized fun clear() {
        if (file.exists() && !file.delete()) error("Could not delete local conversation history.")
    }


    private companion object {
        val MAGIC = byteArrayOf(0x49, 0x52, 0x49, 0x53, 0x01)
        const val HEADER_SIZE = 5
        const val NONCE_SIZE = 12
        const val TAG_SIZE = 16
    }
}


internal object AndroidConversationKeyProvider {
    private const val KEY_ALIAS = "iris.local.conversations.v1"

    fun get(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!createIfMissing) throw IllegalStateException("Local conversation encryption key is missing.")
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


internal fun interface AtomicConversationFileWriter {
    fun write(target: File, bytes: ByteArray)
}
