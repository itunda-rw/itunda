package rw.itunda.jason

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.File

sealed interface DownloadState {
    data object Missing : DownloadState
    data class Running(val done: Long, val total: Long, val waiting: Boolean) : DownloadState
    data object Ready : DownloadState
    data class Failed(val reason: String) : DownloadState
}

/** Downloads go through Android's DownloadManager: it resumes, and keeps going if the app is closed. */
class ModelStore(private val context: Context) {
    private val dm = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("jason", Context.MODE_PRIVATE)
    private val dir: File get() = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }

    fun file(m: Model) = File(dir, m.file)

    /** Removes the models that earlier versions downloaded and this one no longer uses. */
    fun deleteRetired() {
        dir.listFiles()?.filter { it.name.startsWith("Qwen") || it.name.startsWith("sense-voice") }?.forEach { it.delete() }
    }
    private fun part(m: Model) = File(dir, m.file + ".part")

    fun start(m: Model): String? {
        if (StatFs(dir.path).availableBytes < m.approxBytes + 500_000_000L) {
            return "Not enough free space. Free up about ${(m.approxBytes + 500_000_000L) / 1_000_000_000.0} GB."
        }
        cancel(m)
        val request = DownloadManager.Request(Uri.parse(m.url))
            .setTitle("Jason: ${m.title}")
            .setDestinationUri(Uri.fromFile(part(m)))
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        prefs.edit().putLong(m.id, dm.enqueue(request)).putBoolean("data-${m.id}", true).apply()
        return null
    }

    fun cancel(m: Model) {
        val id = prefs.getLong(m.id, -1)
        if (id >= 0) dm.remove(id)
        prefs.edit().remove(m.id).apply()
        part(m).delete()
    }

    fun delete(m: Model) {
        cancel(m)
        file(m).delete()
    }

    fun state(m: Model): DownloadState {
        if (file(m).exists()) return DownloadState.Ready
        val id = prefs.getLong(m.id, -1)
        if (id < 0) return DownloadState.Missing
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return DownloadState.Missing
            fun long(col: String) = c.getLong(c.getColumnIndexOrThrow(col))
            return when (long(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL ->
                    if (part(m).renameTo(file(m))) {
                        prefs.edit().remove(m.id).apply()
                        DownloadState.Ready
                    } else DownloadState.Failed("Could not save the file.")
                DownloadManager.STATUS_FAILED ->
                    DownloadState.Failed("Download failed (code ${long(DownloadManager.COLUMN_REASON)}).")
                // Queued by an earlier version as Wi-Fi only: ask again, so that mobile data works too.
                else -> if (!prefs.getBoolean("data-${m.id}", false)) DownloadState.Missing else DownloadState.Running(
                    long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
                    long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).takeIf { it > 0 } ?: m.approxBytes,
                    long(DownloadManager.COLUMN_STATUS).toInt() == DownloadManager.STATUS_PAUSED,
                )
            }
        }
    }
}
