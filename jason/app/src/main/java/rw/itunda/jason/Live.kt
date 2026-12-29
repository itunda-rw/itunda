package rw.itunda.jason

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** A bus or train on its way: what it is, and when it gets here. */
data class Arrival(val name: String, val words: String)

/** What a live service said: the arrivals, or why there are none. */
data class Board(val arrivals: List<Arrival> = emptyList(), val trouble: String? = null)

private const val GYEONGGI = "https://apis.data.go.kr/6410000"
private const val SEOUL = "http://swopenapi.seoul.go.kr/api/subway"
internal const val BAD_KEY = "키를 확인해줘. 두 서비스 모두 활용신청이 됐는지도."

/** Live arrivals from the government's services, asked with the person's own keys. */
object Live {
    private fun prefs(context: Context) = context.getSharedPreferences("live", Context.MODE_PRIVATE)

    fun key(context: Context, name: String) = prefs(context).getString(name, "").orEmpty()

    fun keep(context: Context, name: String, key: String) = prefs(context).edit().putString(name, key.trim()).apply()

    /** data.go.kr hands out each key twice, encoded and not; either one works here. */
    internal fun encoded(key: String) = if ('%' in key) key else URLEncoder.encode(key, "UTF-8")

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        return try {
            val from = if (connection.responseCode < 400) connection.inputStream else connection.errorStream
            from?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            connection.disconnect()
        }
    }

    /** The first value under [name], however deep: the services wrap their answers differently. */
    private fun find(node: Any?, name: String): Any? = when (node) {
        is JSONObject -> node.opt(name) ?: node.keys().asSequence().firstNotNullOfOrNull { find(node.opt(it), name) }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { find(node.opt(it), name) }
        else -> null
    }

    /** A list, even where a single item arrives on its own. */
    private fun items(node: Any?): List<JSONObject> = when (node) {
        is JSONArray -> (0 until node.length()).mapNotNull { node.optJSONObject(it) }
        is JSONObject -> listOf(node)
        else -> emptyList()
    }

    /** The Gyeonggi ID of the stop nearest to a point, preferring one of the same name. */
    internal fun stationId(body: String, name: String): String? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val close = items(find(json, "busStationList")).filter { it.optInt("distance", 999) <= 80 }
        fun plain(words: String) = words.filter(Char::isLetterOrDigit)
        val chosen = close.filter { plain(it.optString("stationName")) == plain(name) }.ifEmpty { close }
            .minByOrNull { it.optInt("distance", 999) }
        return chosen?.optString("stationId")?.ifEmpty { null }
    }

    internal fun busBoard(body: String): Board {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return Board(trouble = BAD_KEY)
        val buses = items(find(json, "busArrivalList")).mapNotNull { bus ->
            val times = listOf("1", "2").mapNotNull { n ->
                val minutes = bus.optString("predictTime$n").toIntOrNull() ?: return@mapNotNull null
                val before = bus.optString("locationNo$n").toIntOrNull()
                "${minutes}분" + (before?.let { " (${it}번째 전)" } ?: "")
            }
            if (times.isEmpty()) null else Triple(bus.optString("predictTime1").toInt(), bus.optString("routeName"), times.joinToString(", "))
        }
        return Board(buses.sortedBy { it.first }.map { Arrival(it.second, it.third) }, if (buses.isEmpty()) "지금 오는 버스가 없어." else null)
    }

    internal fun trainBoard(body: String): Board {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return Board(trouble = BAD_KEY)
        val trains = items(find(json, "realtimeArrivalList")).map { Arrival(it.optString("trainLineNm"), it.optString("arvlMsg2")) }
        if (trains.isNotEmpty()) return Board(trains)
        val code = find(json, "code")?.toString().orEmpty()
        return Board(trouble = if (code == "INFO-200") "지금은 도착 정보가 없는 역이야." else BAD_KEY)
    }

    /** Buses due at the stop at a point. Call off the main thread. */
    fun buses(context: Context, name: String, lat: Double, lon: Double): Board = runCatching {
        val key = encoded(key(context, "gyeonggi"))
        val around = get("$GYEONGGI/busstationservice/v2/getBusStationAroundListv2?serviceKey=$key&x=$lon&y=$lat&format=json")
        if (!around.trimStart().startsWith("{")) return Board(trouble = BAD_KEY)
        val id = stationId(around, name) ?: return Board(trouble = "경기도 정류장이 아니거나 못 찾았어.")
        busBoard(get("$GYEONGGI/busarrivalservice/v2/getBusArrivalListv2?serviceKey=$key&stationId=$id&format=json"))
    }.getOrElse { Board(trouble = "연결이 안 돼. 인터넷을 확인해줘.") }

    /** Trains due at a station in the Seoul area. Call off the main thread. */
    fun trains(context: Context, station: String): Board = runCatching {
        val name = URLEncoder.encode(station.removeSuffix("역"), "UTF-8").replace("+", "%20")
        trainBoard(get("$SEOUL/${key(context, "seoul")}/json/realtimeStationArrival/0/12/$name"))
    }.getOrElse { Board(trouble = "연결이 안 돼. 인터넷을 확인해줘.") }
}
