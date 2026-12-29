package rw.itunda.jason

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.File

/**
 * The map of South Korea, downloaded once from this project's own release and then used offline.
 * Android's DownloadManager does the work, so it resumes and carries on with the app closed.
 */
object MapStore {
    private const val FROM = "https://github.com/itunda-rw/itunda/releases/download/jason-map/"
    private val FILES = listOf("korea-2.pmtiles", "places.db", "roads.bin", "subway.geojson")
    /** Map files of earlier versions, removed once the new ones are here. */
    private val OLD = listOf("korea.pmtiles")

    sealed interface State {
        data object Missing : State
        data class Running(val done: Long, val total: Long, val waiting: Boolean) : State
        data object Ready : State
        data object Failed : State
    }

    private fun dir(context: Context) = File(context.getExternalFilesDir(null), "map").apply { mkdirs() }
    private fun prefs(context: Context) = context.getSharedPreferences("map", Context.MODE_PRIVATE)

    fun tiles(context: Context) = File(dir(context), FILES[0])
    fun places(context: Context) = File(dir(context), FILES[1])
    fun roads(context: Context) = File(dir(context), FILES[2])
    fun subway(context: Context) = File(dir(context), FILES[3])

    /** True when an earlier map is on the phone and only needs bringing up to date. */
    fun hasOld(context: Context) = OLD.any { File(dir(context), it).exists() }

    fun ready(context: Context) = FILES.all { File(dir(context), it).exists() }

    /** Starts or restarts whatever is not there yet. False when the phone is too full. */
    fun download(context: Context): Boolean {
        if (StatFs(dir(context).path).availableBytes < 2_000_000_000L) return false
        val dm = context.getSystemService(DownloadManager::class.java)
        for (name in FILES) {
            if (File(dir(context), name).exists()) continue
            val old = prefs(context).getLong(name, -1)
            if (old >= 0) dm.remove(old)
            val part = File(dir(context), "$name.part").apply { delete() }
            val request = DownloadManager.Request(Uri.parse(FROM + name))
                .setTitle("Jason: 지도 · map")
                .setDestinationUri(Uri.fromFile(part))
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            prefs(context).edit().putLong(name, dm.enqueue(request)).apply()
        }
        return true
    }

    /** Where the download stands. Finished files are put in place as they are noticed. */
    fun state(context: Context): State {
        val dm = context.getSystemService(DownloadManager::class.java)
        var done = 0L
        var total = 0L
        var waiting = false
        for (name in FILES) {
            val file = File(dir(context), name)
            if (file.exists()) {
                done += file.length()
                total += file.length()
                continue
            }
            val id = prefs(context).getLong(name, -1)
            if (id < 0) return State.Missing
            dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (!c.moveToFirst()) return State.Missing
                fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
                when (long(DownloadManager.COLUMN_STATUS).toInt()) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        if (!File(dir(context), "$name.part").renameTo(file)) return State.Failed
                        done += file.length()
                        total += file.length()
                    }
                    DownloadManager.STATUS_FAILED -> return State.Failed
                    else -> {
                        waiting = waiting || long(DownloadManager.COLUMN_STATUS).toInt() == DownloadManager.STATUS_PAUSED
                        done += long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        total += long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).coerceAtLeast(0)
                    }
                }
            }
        }
        if (!ready(context)) return State.Running(done, total, waiting)
        OLD.forEach { File(dir(context), it).delete() }
        return State.Ready
    }
}
