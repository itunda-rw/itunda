package rw.itunda.iris.memory

import java.io.File
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LocalConversationStoreTest {
    private val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")

    @Test fun encryptedHistoryRoundTripsAndAppends() {
        val directory = Files.createTempDirectory("iris-memory-test").toFile()
        try {
            val store = LocalConversationStore(File(directory, "history.enc"), { key }, Unit)
            val first = StoredConversationMessage("1", "user", "Hello", 100L)
            val second = StoredConversationMessage("2", "assistant", "Hi", 200L)

            assertEquals(listOf(first), store.replaceAndLoad(listOf(first)))
            assertEquals(listOf(first, second), store.append(second))
            assertEquals(listOf(first, second), store.load())
            assertTrue(File(directory, "history.enc").readBytes().take(5).toByteArray()
                .contentEquals(byteArrayOf(0x49, 0x52, 0x49, 0x53, 0x01)))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun tamperedCiphertextIsRejected() {
        val directory = Files.createTempDirectory("iris-memory-tamper").toFile()
        try {
            val file = File(directory, "history.enc")
            val store = LocalConversationStore(file, { key }, Unit)
            store.replace(listOf(StoredConversationMessage("1", "user", "Secret", 100L)))
            val bytes = file.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
            file.writeBytes(bytes)

            try {
                store.load()
                fail("Tampered ciphertext must not be accepted.")
            } catch (_: javax.crypto.AEADBadTagException) {
                // Expected: AES-GCM authentication rejects modified ciphertext.
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun unavailableKeyDoesNotOverwriteExistingCiphertext() {
        val directory = Files.createTempDirectory("iris-memory-key").toFile()
        try {
            val file = File(directory, "history.enc")
            LocalConversationStore(file, { key }, Unit)
                .replace(listOf(StoredConversationMessage("1", "user", "Keep me", 100L)))
            val before = file.readBytes()
            val lockedStore = LocalConversationStore(file, { throw IllegalStateException("Key unavailable") }, Unit)

            try {
                lockedStore.load()
                fail("Missing key must fail closed.")
            } catch (_: IllegalStateException) { }
            assertTrue(before.contentEquals(file.readBytes()))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun concurrentAppendsPreserveEveryMessage() {
        val directory = Files.createTempDirectory("iris-memory-concurrent").toFile()
        val executor = java.util.concurrent.Executors.newFixedThreadPool(8)
        try {
            val store = LocalConversationStore(File(directory, "history.enc"), { key }, Unit)
            val messages = (1..40).map { index ->
                StoredConversationMessage(index.toString(), "user", "Message $index", index.toLong())
            }
            val futures = messages.map { message ->
                executor.submit { store.append(message) }
            }
            futures.forEach { it.get() }

            val restored = store.load()
            assertEquals(messages.map { it.id }.toSet(), restored.map { it.id }.toSet())
            assertEquals(messages.size, restored.size)
        } finally {
            executor.shutdownNow()
            directory.deleteRecursively()
        }
    }


    @Test fun failedAtomicWritePreservesPreviousEncryptedHistory() {
        val directory = Files.createTempDirectory("iris-memory-write-failure").toFile()
        try {
            val file = File(directory, "history.enc")
            val original = LocalConversationStore(file, { key }, Unit)
            val first = StoredConversationMessage("1", "user", "Original", 100L)
            original.replace(listOf(first))
            val before = file.readBytes()
            val failingWriter = AtomicConversationFileWriter { target, _ ->
                File(target.parentFile, "${target.name}.tmp").writeBytes(byteArrayOf(1, 2, 3))
                throw java.io.IOException("Simulated interrupted atomic promotion")
            }
            val interrupted = LocalConversationStore(file, { key }, failingWriter, Unit)

            try {
                interrupted.replace(listOf(StoredConversationMessage("2", "user", "Replacement", 200L)))
                fail("A failed atomic promotion must be surfaced.")
            } catch (_: java.io.IOException) { }

            assertTrue(before.contentEquals(file.readBytes()))
            assertEquals(listOf(first), original.load())
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun LocalConversationStore.replaceAndLoad(
        messages: List<StoredConversationMessage>
    ): List<StoredConversationMessage> {
        replace(messages)
        return load()
    }
}
