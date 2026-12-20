package rw.itunda.iris.models

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class DownloadProgress(val receivedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes <= 0) 0f else (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

class ModelDownloader(private val storage: ModelStorage) {
    suspend fun downloadAndInstall(
        model: ModelDescriptor,
        onProgress: (DownloadProgress) -> Unit = {},
    ): InstalledModel = withContext(Dispatchers.IO) {
        require(model.sourceUrl.startsWith("https://")) { "Model source must use HTTPS." }
        val source = URL(model.sourceUrl)
        require(source.host.equals(model.sourceHost, ignoreCase = true)) { "Model source host is not approved." }
        require(model.fileName.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid model filename." }
        require(model.sizeBytes > 0 && model.sha256.matches(Regex("[A-Fa-f0-9]{64}"))) {
            "Model size or SHA-256 metadata is invalid."
        }
        require(model.licenseUrl.startsWith("https://")) { "A reviewed HTTPS license URL is required." }
        require(storage.availableBytes() >= model.sizeBytes + 64L * 1024 * 1024) {
            "Not enough free storage for this model."
        }

        val partial = storage.partialFile(model)
        require(partial.length() <= model.sizeBytes) { "Partial model exceeds expected size." }
        var offset = partial.length()
        var connection: HttpURLConnection? = null
        try {
            connection = (source.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
            }
            val code = connection.responseCode
            if (offset > 0 && code != HttpURLConnection.HTTP_PARTIAL) {
                partial.delete()
                offset = 0
                connection.disconnect()
                connection = (source.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("Accept-Encoding", "identity")
                }
            }
            val active = connection!!
            require(active.responseCode == HttpURLConnection.HTTP_OK ||
                (offset > 0 && active.responseCode == HttpURLConnection.HTTP_PARTIAL)) {
                "Model server returned HTTP ${active.responseCode}."
            }
            val expectedRemaining = model.sizeBytes - offset
            val declared = active.getHeaderFieldLong("Content-Length", -1L)
            require(declared < 0 || declared == expectedRemaining) {
                "Model server returned an unexpected content length."
            }
            if (offset > 0) {
                val range = active.getHeaderField("Content-Range") ?: ""
                require(range.startsWith("bytes $offset-")) { "Invalid partial-content range." }
            }

            active.inputStream.buffered().use { input ->
                partial.outputStream().buffered(if (offset > 0) 64 * 1024 else 64 * 1024).use { output ->
                    // FileOutputStream appends only when explicitly requested.
                }
            }
            // Re-open in append mode after validating the response headers.
            java.io.FileOutputStream(partial, offset > 0).buffered(64 * 1024).use { output ->
                active.inputStream.buffered(64 * 1024).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var received = offset
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        require(received <= model.sizeBytes) { "Downloaded model exceeds expected size." }
                        output.write(buffer, 0, count)
                        onProgress(DownloadProgress(received, model.sizeBytes))
                    }
                    output.flush()
                    require(received == model.sizeBytes) { "Model download is incomplete." }
                }
            }
            storage.verifyAndPromote(model, partial).also {
                partial.delete()
                onProgress(DownloadProgress(model.sizeBytes, model.sizeBytes))
            }
        } finally {
            connection?.disconnect()
        }
    }
}
