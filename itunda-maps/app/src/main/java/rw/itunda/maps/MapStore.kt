package rw.itunda.maps

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.zip.GZIPInputStream

/**
 * The map of Rwanda, downloaded once from this project's own release and then used offline.
 * Android's DownloadManager does the work, so it resumes and carries on with the app closed.
 */
object MapStore {
    internal const val FROM = "https://github.com/itunda-rw/itunda/releases/download/itunda-maps-data/"
    private val FILES = listOf("rwanda-5.pmtiles", "places-8.db", "roads-4.bin", "bus-2.json.gz", "terrain-1.pmtiles", "more-5.geojson", "cover-1.pmtiles", "photos-1.db", "areas-3.db", "cameras-1.json", "numbers-4.bin")
    /** Map files of earlier versions, removed once the new ones are here. */
    private val OLD = listOf("rwanda.pmtiles", "rwanda-2.pmtiles", "places.db", "roads.bin", "places-2.db", "bus-1.json.gz", "rwanda-3.pmtiles", "more-1.geojson", "places-3.db", "places-4.db", "more-2.geojson", "places-5.db", "more-3.geojson", "areas-1.db", "places-6.db", "more-4.geojson", "areas-2.db", "roads-2.bin", "rwanda-4.pmtiles", "places-7.db", "roads-3.bin", "numbers-1.bin", "numbers-2.bin", "numbers-3.bin")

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
    fun terrain(context: Context) = File(dir(context), FILES[4])
    fun more(context: Context) = File(dir(context), FILES[5])
    fun cover(context: Context) = File(dir(context), FILES[6])
    fun photos(context: Context) = File(dir(context), FILES[7])
    fun areas(context: Context) = File(dir(context), FILES[8])
    fun cameras(context: Context) = File(dir(context), FILES[9])
    fun numbers(context: Context) = File(dir(context), FILES[10])

    /** True when an earlier map is on the phone and only needs bringing up to date. */
    fun hasOld(context: Context) = OLD.any { File(dir(context), it).exists() }

    fun ready(context: Context) = FILES.all { File(dir(context), it).exists() }

    private var loaded: Router? = null

    /** The roads, read straight from the file; null until it is on the phone. */
    @Synchronized
    fun router(context: Context): Router? = loaded ?: File(dir(context), FILES[2]).takeIf { it.exists() }?.let { file ->
        RandomAccessFile(file, "r").use { Router(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }.also { loaded = it }
    }

    private var buses: Bus? = null

    @Synchronized
    fun bus(context: Context): Bus? = buses ?: File(dir(context), FILES[3]).takeIf { it.exists() }?.let { file ->
        val all = JSONObject(GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() })
        val stops = all.getJSONArray("stops")
        val routes = all.getJSONArray("routes")
        Bus(
            (0 until stops.length()).map { stops.getJSONArray(it).let { s -> BusStop(s.getString(0), s.getDouble(1), s.getDouble(2)) } },
            (0 until routes.length()).map { i ->
                val route = routes.getJSONArray(i)
                val at = route.getJSONArray(2)
                BusLine(route.getString(0), List(at.length()) { at.getInt(it) }, route.optString(3))
            },
        ).also { buses = it }
    }

    /** What the whole map weighs, give or take, for saying so before it is fetched. */
    internal const val BYTES = 287_000_000L

    internal enum class Next { Leave, Take, Start }

    /** What to do about one file, by where DownloadManager says it stands (null when it knows nothing of it). */
    internal fun next(status: Int?): Next = when (status) {
        DownloadManager.STATUS_SUCCESSFUL -> Next.Take
        DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> Next.Leave
        else -> Next.Start
    }

    private fun status(dm: DownloadManager, id: Long): Int? = dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
        if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
    }

    /**
     * Starts whatever is neither there nor on its way; what has arrived or is arriving is never thrown away.
     * False when the phone is too full.
     */
    fun download(context: Context): Boolean {
        if (StatFs(dir(context).path).availableBytes < 800_000_000L) return false
        val dm = context.getSystemService(DownloadManager::class.java)
        for (name in FILES) {
            if (File(dir(context), name).exists()) continue
            val old = prefs(context).getLong(name, -1)
            if (old >= 0) {
                val then = next(status(dm, old))
                if (then == Next.Leave) continue
                if (then == Next.Take && File(dir(context), "$name.part").renameTo(File(dir(context), name))) continue
                dm.remove(old)
            }
            val part = File(dir(context), "$name.part").apply { delete() }
            val request = DownloadManager.Request(Uri.parse(FROM + name))
                .setTitle("itunda Maps")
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
        var failed = false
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
                        if (File(dir(context), "$name.part").renameTo(file)) {
                            done += file.length()
                            total += file.length()
                        } else failed = true
                    }
                    DownloadManager.STATUS_FAILED -> failed = true
                    else -> {
                        waiting = waiting || long(DownloadManager.COLUMN_STATUS).toInt() == DownloadManager.STATUS_PAUSED
                        done += long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        total += long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).coerceAtLeast(0)
                    }
                }
            }
        }
        if (failed) return State.Failed
        if (!ready(context)) return State.Running(done, total.coerceAtLeast(BYTES), waiting)
        OLD.forEach { File(dir(context), it).delete() }
        return State.Ready
    }
}
