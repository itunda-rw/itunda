package rw.itunda.jason

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import org.json.JSONArray
import org.json.JSONObject

/** The buses: official Seoul and Gyeonggi routes packed with the app, plus the map file for elsewhere. */
object BusData {
    private const val FROM = "https://github.com/itunda-rw/itunda/releases/download/jason-map/bus-1.json.gz"
    @Volatile private var loaded: Bus? = null

    /** Without the map file and no way to get it now, only the official routes. Call off the main thread. */
    fun bus(context: Context): Bus? = loaded ?: synchronized(this) {
        loaded ?: run {
            val official = runCatching { context.assets.open("buses.bin").use { buses -> context.assets.open("bustimes.bin").use { officialBuses(buses, it) } } }.getOrNull()
            val map = runCatching {
                val file = File(MapStore.tiles(context).parentFile, "bus-1.json.gz")
                if (!file.exists()) fetch(file)
                read(JSONObject(GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() }))
            }.getOrNull()
            val all = if (official != null && map != null) withOthers(official, map) else official ?: map
            // Keep it only when complete, so that a failed download is tried again.
            all?.also { if (map != null) loaded = it }
        }
    }

    private fun fetch(file: File) {
        val part = File(file.path + ".part")
        val connection = URL(FROM).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 20_000
        try {
            check(connection.responseCode == 200)
            connection.inputStream.use { from -> part.outputStream().use { from.copyTo(it) } }
            check(part.renameTo(file))
        } finally {
            connection.disconnect()
            part.delete()
        }
    }

    private fun <T> JSONArray.list(item: (Int) -> T): List<T> = (0 until length()).map(item)

    private fun read(json: JSONObject): Bus {
        val stops = json.getJSONArray("stops")
        val routes = json.getJSONArray("routes")
        return Bus(
            stops.list { stops.getJSONArray(it).let { s -> Stop(s.getString(0), s.getDouble(1), s.getDouble(2)) } },
            routes.list {
                val route = routes.getJSONArray(it)
                val order = route.getJSONArray(2)
                BusRoute(route.getString(0), route.getString(1), order.list(order::getInt))
            },
        )
    }
}
