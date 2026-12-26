package rw.itunda.iris.learning

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

enum class OwnerPinResult { SUCCESS, NOT_CONFIGURED, INVALID_PIN, LOCKED_OUT }

/**
 * Device-local owner gate for approving learning candidates.
 *
 * The first person to complete setup claims owner access on this installation.
 * PIN verifier and lockout state are encrypted with an Android Keystore AES key.
 * This is an app-local gate, not proof of a legal identity or a server account.
 */
class OwnerAccessStore(context: Context) {
    private val file = File(context.filesDir, "private/luna-owner-access.enc")

    @Synchronized fun isConfigured(): Boolean = readStateOrNull() != null

    @Synchronized fun configure(pin: CharArray) {
        require(validPin(pin)) { "Choose a PIN containing 6 to 12 digits." }
        check(readStateOrNull() == null) { "Owner access is already configured." }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val verifier = derive(pin, salt)
        writeState(State(salt, verifier, failedAttempts = 0, lockUntilEpochMillis = 0L))
        pin.fill('\u0000')
    }

    @Synchronized fun verify(pin: CharArray): OwnerPinResult {
        val state = readStateOrNull() ?: run {
            pin.fill('\u0000')
            return OwnerPinResult.NOT_CONFIGURED
        }
        val now = System.currentTimeMillis()
        if (now < state.lockUntilEpochMillis) {
            pin.fill('\u0000')
            return OwnerPinResult.LOCKED_OUT
        }
        if (!validPin(pin)) {
            pin.fill('\u0000')
            return recordFailure(state)
        }
        val matches = MessageDigest.isEqual(derive(pin, state.salt), state.verifier)
        pin.fill('\u0000')
        if (matches) {
            writeState(state.copy(failedAttempts = 0, lockUntilEpochMillis = 0L))
            return OwnerPinResult.SUCCESS
        }
        return recordFailure(state)
    }

    private fun recordFailure(state: State): OwnerPinResult {
        val attempts = state.failedAttempts + 1
        val lockedUntil = if (attempts >= MAX_ATTEMPTS) {
            System.currentTimeMillis() + LOCKOUT_MILLIS
        } else 0L
        writeState(state.copy(failedAttempts = if (lockedUntil > 0L) 0 else attempts, lockUntilEpochMillis = lockedUntil))
        return if (lockedUntil > 0L) OwnerPinResult.LOCKED_OUT else OwnerPinResult.INVALID_PIN
    }

    private fun validPin(pin: CharArray): Boolean = pin.size in 6..12 && pin.all { it in '0'..'9' }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, PBKDF2_ITERATIONS, VERIFIER_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun readStateOrNull(): State? {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        require(bytes.size > MAGIC.size + NONCE_BYTES + TAG_BYTES && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "Owner access data is damaged. Learning review remains locked."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(false), GCMParameterSpec(128, bytes.copyOfRange(MAGIC.size, MAGIC.size + NONCE_BYTES)))
        cipher.updateAAD(MAGIC)
        val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(MAGIC.size + NONCE_BYTES, bytes.size)), StandardCharsets.UTF_8))
        return State(
            salt = json.getString("salt").decodeHex(),
            verifier = json.getString("verifier").decodeHex(),
            failedAttempts = json.getInt("failedAttempts"),
            lockUntilEpochMillis = json.getLong("lockUntil"),
        )
    }

    private fun writeState(state: State) {
        val json = JSONObject()
            .put("salt", state.salt.toHex())
            .put("verifier", state.verifier.toHex())
            .put("failedAttempts", state.failedAttempts)
            .put("lockUntil", state.lockUntilEpochMillis)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider(true))
        cipher.updateAAD(MAGIC)
        val encrypted = cipher.doFinal(json.toString().toByteArray(StandardCharsets.UTF_8))
        val bytes = ByteBuffer.allocate(MAGIC.size + cipher.iv.size + encrypted.size)
            .put(MAGIC).put(cipher.iv).put(encrypted).array()
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeBytes(bytes)
        try {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    private fun keyProvider(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "Owner access encryption key is missing. Learning review remains locked." }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    private data class State(
        val salt: ByteArray,
        val verifier: ByteArray,
        val failedAttempts: Int,
        val lockUntilEpochMillis: Long,
    )

    private companion object {
        const val KEY_ALIAS = "luna.owner.access.v1"
        const val SALT_BYTES = 16
        const val VERIFIER_BITS = 256
        const val PBKDF2_ITERATIONS = 210_000
        const val MAX_ATTEMPTS = 5
        const val LOCKOUT_MILLIS = 5 * 60 * 1000L
        const val NONCE_BYTES = 12
        const val TAG_BYTES = 16
        val MAGIC = byteArrayOf(0x4C, 0x55, 0x4E, 0x41, 0x4F, 0x01)
        val random = SecureRandom()
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
private fun String.decodeHex(): ByteArray {
    require(length % 2 == 0 && all { it in "0123456789abcdef" }) { "Invalid encrypted owner access data." }
    return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
