package rw.itunda.maps

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.HillshadeLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.RasterSource
import java.io.File

/**
 * The satellite picture: a file of its own that is only fetched when asked for, since most people will not
 * want to pay for it in mobile data.
 */
object Satellite {
    private const val NAME = "satellite-1.pmtiles"

    private fun file(context: Context) = File(MapStore.tiles(context).parentFile, NAME)
    private fun prefs(context: Context) = context.getSharedPreferences("map", Context.MODE_PRIVATE)

    fun here(context: Context) = file(context).exists()
    fun on(context: Context) = here(context) && prefs(context).getBoolean("satellite", false)
    fun show(context: Context, on: Boolean) = prefs(context).edit().putBoolean("satellite", on).commit()

    /** Megabytes so far while it downloads; null when nothing is under way. Puts a finished file in place. */
    fun progress(context: Context): Long? {
        val id = prefs(context).getLong(NAME, -1)
        if (id < 0 || here(context)) return null
        context.getSystemService(DownloadManager::class.java).query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return null
            fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
            return when (long(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    File(file(context).path + ".part").renameTo(file(context))
                    show(context, true)
                    null
                }
                DownloadManager.STATUS_FAILED -> null
                else -> long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) / 1_000_000
            }
        }
    }

    fun download(context: Context) {
        val dm = context.getSystemService(DownloadManager::class.java)
        val old = prefs(context).getLong(NAME, -1)
        if (old >= 0) dm.remove(old)
        val part = File(file(context).path + ".part").apply { delete() }
        val request = DownloadManager.Request(Uri.parse(MapStore.FROM + NAME))
            .setTitle("itunda Maps")
            .setDestinationUri(Uri.fromFile(part))
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        prefs(context).edit().putLong(NAME, dm.enqueue(request)).apply()
    }

    /** Lays the picture under the roads and names: what was painted gives way to what was photographed. */
    fun lay(context: Context, style: Style) {
        style.layers.forEach { layer ->
            when (layer) {
                is FillLayer, is HillshadeLayer -> style.removeLayer(layer)
                is LineLayer -> if (layer.sourceLayer == "road") layer.setProperties(PropertyFactory.lineOpacity(0.6f))
                else -> {}
            }
        }
        style.addSource(RasterSource("satellite", "pmtiles://file://${file(context).absolutePath}", 256))
        style.addLayerAbove(RasterLayer("satellite", "satellite"), "land")
    }
}
