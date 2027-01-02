package rw.itunda.maps

import android.content.Context
import org.json.JSONArray
import kotlin.math.cos
import kotlin.math.hypot

/** A speed or red-light camera as a driver reported it. [limit] is 0 when nobody wrote it down. */
data class Camera(val lat: Double, val lon: Double, val limit: Int)

/** One of them on the way being driven, so many metres along it. */
data class OnTheWay(val camera: Camera, val at: Double)

/** This close to the line of the way, in metres, a camera watches it. */
private const val BESIDE = 30.0

object Cameras {
    private var all: List<Camera>? = null

    @Synchronized
    fun load(context: Context): List<Camera> = all ?: runCatching {
        val list = JSONArray(MapStore.cameras(context).readText())
        List(list.length()) { i -> list.getJSONArray(i).let { Camera(it.getDouble(0), it.getDouble(1), it.getInt(2)) } }
    }.getOrDefault(emptyList()).also { if (it.isNotEmpty()) all = it }

    /** Those beside [line] (lat, lon pairs), in the order they are passed. */
    fun along(cameras: List<Camera>, line: DoubleArray): List<OnTheWay> {
        val found = ArrayList<OnTheWay>()
        cameras.forEach { camera ->
            val squeeze = cos(Math.toRadians(camera.lat))
            var before = 0.0
            var best = BESIDE
            var at = -1.0
            for (i in 0 until line.size / 2 - 1) {
                val ax = (line[i * 2 + 1] - camera.lon) * 111_320 * squeeze
                val ay = (line[i * 2] - camera.lat) * 111_320
                val dx = (line[i * 2 + 3] - camera.lon) * 111_320 * squeeze - ax
                val dy = (line[i * 2 + 2] - camera.lat) * 111_320 - ay
                val size = dx * dx + dy * dy
                val t = if (size == 0.0) 0.0 else (-(ax * dx + ay * dy) / size).coerceIn(0.0, 1.0)
                val away = hypot(ax + dx * t, ay + dy * t)
                val long = PlaceSearch.meters(line[i * 2], line[i * 2 + 1], line[i * 2 + 2], line[i * 2 + 3])
                if (away < best) {
                    best = away
                    at = before + long * t
                }
                before += long
            }
            if (at >= 0) found.add(OnTheWay(camera, at))
        }
        return found.sortedBy { it.at }
    }
}
