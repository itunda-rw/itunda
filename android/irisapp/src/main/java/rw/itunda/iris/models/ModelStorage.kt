package rw.itunda.iris.models

import android.content.Context
import java.io.File
import java.security.MessageDigest

data class ModelStorageStatus(
    val availableBytes: Long,
    val installedModels: List<InstalledModel>,
)

data class InstalledModel(
    val id: String,
    val file: File,
    val sizeBytes: Long,
    val sha256: String,
)

/** Local-only model storage. Downloads are a separate, not-yet-enabled capability. */
class ModelStorage(context: Context) {
    private val modelDirectory = File(context.filesDir, "models").apply { mkdirs() }

    fun availableBytes(): Long = modelDirectory.usableSpace

    fun findInstalled(model: ModelDescriptor): InstalledModel? {
        val file = File(modelDirectory, model.fileName)
        if (!file.isFile || file.length() != model.sizeBytes) return null
        val digest = sha256(file)
        if (!digest.equals(model.sha256, ignoreCase = true)) return null
        return InstalledModel(model.id, file, file.length(), digest)
    }

    fun verifyAndPromote(model: ModelDescriptor, temporaryFile: File): InstalledModel {
        require(temporaryFile.isFile) { "Model download is missing." }
        require(temporaryFile.length() == model.sizeBytes) { "Model size does not match catalog." }
        val digest = sha256(temporaryFile)
        require(digest.equals(model.sha256, ignoreCase = true)) { "Model checksum verification failed." }

        val destination = File(modelDirectory, model.fileName)
        val staging = File(modelDirectory, "${model.fileName}.verified")
        temporaryFile.copyTo(staging, overwrite = true)
        if (destination.exists() && !destination.delete()) {
            staging.delete()
            error("Could not replace the previous model.")
        }
        check(staging.renameTo(destination)) { "Could not finalize model installation." }
        return InstalledModel(model.id, destination, destination.length(), digest)
    }

    fun delete(model: ModelDescriptor): Boolean {
        val file = File(modelDirectory, model.fileName)
        return !file.exists() || file.delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
