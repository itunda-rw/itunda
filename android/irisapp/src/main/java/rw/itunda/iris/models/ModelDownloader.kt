package rw.itunda.iris.models

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.coroutines.coroutineContext

data class DownloadProgress(val receivedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes <= 0) 0f else (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

class ModelDownloader(private val storage: ModelStorage) {
    suspend fun downloadAndInstall(
        model: ModelDescriptor,
        licenseAccepted: Boolean,
        onProgress: (DownloadProgress) -> Unit = {},
    ): InstalledModel = withContext(Dispatchers.IO) {
        require(licenseAccepted) { "The model license must be reviewed and accepted before download." }
        require(model.sourceUrl.startsWith("https://")) { "Model source must use HTTPS." }
        val source = URL(model.sourceUrl)
        require(source.host.equals(model.sourceHost, ignoreCase = true)) { "Model source host is not approved." }
        require(model.fileName.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid model filename." }
        require(model.sizeBytes > 0 && model.sha256.matches(Regex("[A-Fa-f0-9]{64}"))) {
            "Model size or SHA-256 metadata is invalid."
        }
        require(model.licenseUrl.startsWith("https://")) { "A reviewed HTTPS license URL is required." }

        val partial = storage.partialFile(model)
        require(partial.length() <= model.sizeBytes) { "Partial model exceeds expected size." }
        var offset = partial.length()
        require(storage.availableBytes() >= (model.sizeBytes - offset) + 64L * 1024 * 1024) {
            "Not enough free storage to finish this model download."
        }
        val job = coroutineContext[kotlinx.coroutines.Job]
        var connection: HttpURLConnection? = null
        try {
            var active = openFollowingApprovedRedirects(source, offset, model).also { connection = it }
            var code = active.responseCode
            if (offset > 0 && code != HttpURLConnection.HTTP_PARTIAL) {
                partial.delete()
                offset = 0
                active.disconnect()
                active = openFollowingApprovedRedirects(source, 0, model).also { connection = it }
                code = active.responseCode
            }
            require(code == HttpURLConnection.HTTP_OK ||
                (offset > 0 && code == HttpURLConnection.HTTP_PARTIAL)) {
                "Model server returned HTTP $code."
            }
            val expectedRemaining = model.sizeBytes - offset
            val declared = active.getHeaderFieldLong("Content-Length", -1L)
            require(declared < 0 || declared == expectedRemaining) {
                "Model server returned an unexpected content length."
            }
            if (offset > 0) {
                val range = active.getHeaderField("Content-Range") ?: ""
                require(isValidModelContentRange(range, offset, model.sizeBytes)) { "Invalid partial-content range." }
            }

            FileOutputStream(partial, offset > 0).buffered(64 * 1024).use { output ->
                active.inputStream.buffered(64 * 1024).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var received = offset
                    var lastReported = offset
                    while (true) {
                        job?.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        require(received <= model.sizeBytes) { "Downloaded model exceeds expected size." }
                        output.write(buffer, 0, count)
                        if (received == model.sizeBytes || received - lastReported >= 1024 * 1024) {
                            lastReported = received
                            onProgress(DownloadProgress(received, model.sizeBytes))
                        }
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

    private fun openFollowingApprovedRedirects(
        initialUrl: URL,
        offset: Long,
        model: ModelDescriptor,
    ): HttpURLConnection {
        var current = initialUrl
        repeat(MAX_REDIRECTS + 1) { redirectCount ->
            require(current.protocol == "https") { "Model redirects must remain on HTTPS." }
            require(current.userInfo == null) { "Model URL must not contain user information." }
            require(current.host.lowercase() in model.allowedRedirectHosts.map { it.lowercase() }) {
                "Model download redirected to an unapproved host: ${current.host}"
            }
            val connection = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
            }
            val code = connection.responseCode
            if (code !in REDIRECT_CODES) return connection
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            require(redirectCount < MAX_REDIRECTS && !location.isNullOrBlank()) {
                "Model server returned too many or invalid redirects."
            }
            current = URI(current.toString()).resolve(location).toURL()
        }
        error("Model redirect limit exceeded.")
    }

    private companion object {
        const val MAX_REDIRECTS = 4
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

internal fun isValidModelContentRange(value: String, offset: Long, total: Long): Boolean {
    if (offset < 0 || total <= 0 || offset >= total) return false
    val match = Regex("^bytes ([0-9]+)-([0-9]+)/([0-9]+)$").matchEntire(value.trim()) ?: return false
    val start = match.groupValues[1].toLongOrNull() ?: return false
    val end = match.groupValues[2].toLongOrNull() ?: return false
    val declaredTotal = match.groupValues[3].toLongOrNull() ?: return false
    return start == offset && end == total - 1 && declaredTotal == total
}
