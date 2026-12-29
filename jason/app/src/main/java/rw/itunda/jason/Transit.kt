package rw.itunda.jason

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** The subway lines: a small file beside the map, fetched the first time it is wanted. */
object Transit {
    private const val FROM = "https://github.com/itunda-rw/itunda/releases/download/jason-map/transit-2.json"
    @Volatile private var loaded: Subway? = null

    /** Null without the file and no way to get it now. Call off the main thread. */
    fun subway(context: Context): Subway? = loaded ?: synchronized(this) {
        loaded ?: runCatching {
            val file = File(MapStore.tiles(context).parentFile, "transit-2.json")
            if (!file.exists()) fetch(file)
            val json = JSONObject(file.readText())
            Subway(lines(json), exits(json)).also { loaded = it }
        }.getOrNull()
    }

    private fun fetch(file: File) {
        val part = File(file.path + ".part")
        val connection = URL(FROM).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 15_000
        try {
            check(connection.responseCode == 200)
            connection.inputStream.use { from -> part.outputStream().use { from.copyTo(it) } }
            check(part.renameTo(file))
        } finally {
            connection.disconnect()
            part.delete()
        }
    }

    private fun exits(json: JSONObject): List<Exit> {
        val list = json.optJSONArray("exits") ?: return emptyList()
        return (0 until list.length()).map { list.getJSONArray(it).let { e -> Exit(e.getString(0), e.getDouble(1), e.getDouble(2)) } }
    }

    private fun lines(json: JSONObject): List<TransitLine> {
        val lines = json.getJSONArray("lines")
        return (0 until lines.length()).map { i ->
            val line = lines.getJSONObject(i)
            val stops = line.getJSONArray("stops")
            TransitLine(
                line.getString("name"),
                line.getString("colour"),
                (0 until stops.length()).map { stops.getJSONArray(it).let { s -> Stop(s.getString(0), s.getDouble(1), s.getDouble(2)) } },
            )
        }
    }
}
