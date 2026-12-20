package rw.itunda.iris.memory

import java.io.File
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LocalSemanticMemoryStoreTest {
    private val key = SecretKeySpec(ByteArray(32) { (it + 11).toByte() }, "AES")

    @Test fun savesEditsListsAndDeletesOnlyRequestedMemory() {
        val directory = Files.createTempDirectory("iris-semantic-memory").toFile()
        try {
            val store = LocalSemanticMemoryStore(
                File(directory, "memories.enc"),
                { create -> if (create) key else key },
                AtomicConversationFileWriter { target, bytes -> target.writeBytes(bytes) },
                Unit,
            )
            val profile = SavedMemory(id = "profile-1", category = "profile", content = "Lives in Korea", createdAtEpochMillis = 100L, updatedAtEpochMillis = 100L)
            val preference = SavedMemory(id = "pref-1", category = "preference", content = "Prefers concise answers", createdAtEpochMillis = 110L, updatedAtEpochMillis = 110L)

            assertEquals(listOf(profile), store.save(profile))
            assertEquals(2, store.save(preference).size)
            val edited = profile.copy(content = "Lives in Suwon", updatedAtEpochMillis = 120L)
            assertEquals(2, store.save(edited).size)
            assertEquals("Lives in Suwon", store.list().first { it.id == "profile-1" }.content)
            assertEquals(listOf(preference), store.delete("profile-1"))
            assertEquals(listOf(preference), store.list())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun rejectsUnsupportedCategoryAndBlankOrOversizedContent() {
        val invalid = listOf(
            SavedMemory(category = "medical", content = "Sensitive"),
            SavedMemory(category = "profile", content = "  "),
            SavedMemory(category = "profile", content = "x".repeat(501)),
        )
        invalid.forEach { memory ->
            try {
                SemanticMemoryRules.validate(memory)
                fail("Invalid memory must be rejected.")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun missingKeyDoesNotReplaceExistingCiphertext() {
        val directory = Files.createTempDirectory("iris-semantic-key").toFile()
        try {
            val file = File(directory, "memories.enc")
            val store = LocalSemanticMemoryStore(
                file,
                { create -> if (create) key else key },
                AtomicConversationFileWriter { target, bytes -> target.writeBytes(bytes) },
                Unit,
            )
            store.save(SavedMemory(category = "goal", content = "Learn Japanese"))
            val before = file.readBytes()
            val unavailable = LocalSemanticMemoryStore(
                file,
                { create -> if (create) key else throw IllegalStateException("Key missing") },
                AtomicConversationFileWriter { target, bytes -> target.writeBytes(bytes) },
                Unit,
            )
            try {
                unavailable.list()
                fail("Reading must fail closed when the key is missing.")
            } catch (_: IllegalStateException) { }
            assertTrue(before.contentEquals(file.readBytes()))
        } finally {
            directory.deleteRecursively()
        }
    }
}
