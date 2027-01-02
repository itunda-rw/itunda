package rw.itunda.maps

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject

/*
 * The last metres to a house are given in words here: the colour of the gate, what it is next to. The words are
 * kept on the phone, go out with the place when it is shared, and are read back from such a message.
 */

private val MARKS = listOf("How to find it:", "Uko wahagera:")
private const val LONGEST = 160

/** The line that carries the words in a shared message; empty when there are none. */
fun findLine(words: String): String = if (words.isEmpty()) "" else t("How to find it: ", "Uko wahagera: ") + words

/** The words in a message someone sent, in either language, without any link that ran on after them. */
fun findWords(text: String): String {
    val mark = MARKS.firstOrNull { text.contains(it, ignoreCase = true) } ?: return ""
    val after = text.substring(text.indexOf(mark, ignoreCase = true) + mark.length)
    return after.substringBefore('\n').substringBefore("http").substringBefore("geo:").trim().take(LONGEST)
}

internal object FindIt {
    /** Closer than this is the same door. */
    private const val SAME = 12.0

    private data class Note(val lat: Double, val lon: Double, val words: String, val own: Boolean)

    private fun prefs(context: Context) = context.getSharedPreferences("find", Context.MODE_PRIVATE)

    private fun all(context: Context): List<Note> = runCatching {
        val list = JSONArray(prefs(context).getString("notes", "[]"))
        (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            Note(o.getDouble("lat"), o.getDouble("lon"), o.getString("words"), o.optBoolean("own"))
        }
    }.getOrDefault(emptyList())

    private fun here(note: Note, lat: Double, lon: Double) = PlaceSearch.meters(note.lat, note.lon, lat, lon) < SAME

    fun at(context: Context, lat: Double, lon: Double): String = all(context).firstOrNull { here(it, lat, lon) }?.words.orEmpty()

    private fun put(context: Context, lat: Double, lon: Double, words: String, own: Boolean) {
        val rest = all(context).filterNot { here(it, lat, lon) }
        val list = if (words.isBlank()) rest else listOf(Note(lat, lon, words.trim().take(LONGEST), own)) + rest
        val out = JSONArray()
        list.forEach { out.put(JSONObject().put("lat", it.lat).put("lon", it.lon).put("words", it.words).put("own", it.own)) }
        prefs(context).edit().putString("notes", out.toString()).apply()
    }

    /** What the person typed themselves; blank takes the note away. */
    fun write(context: Context, lat: Double, lon: Double, words: String) = put(context, lat, lon, words.replace('\n', ' '), true)

    /** What came in a message. It never replaces words the person wrote. */
    fun received(context: Context, lat: Double, lon: Double, message: String) {
        val words = findWords(message)
        if (words.isNotEmpty() && all(context).none { it.own && here(it, lat, lon) }) put(context, lat, lon, words, false)
    }

    fun ask(context: Context, lat: Double, lon: Double, saved: () -> Unit) {
        val field = EditText(context).apply {
            setText(at(context, lat, lon))
            hint = t("Blue gate, after the kiosk", "Urugi rw'ubururu, urenze butike")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 3
            filters = arrayOf(android.text.InputFilter.LengthFilter(LONGEST))
        }
        AlertDialog.Builder(context).setTitle(t("How to find it", "Uko wahagera")).setView(field)
            .setPositiveButton(t("Save", "Bika")) { _, _ -> write(context, lat, lon, field.text.toString()); saved() }
            .setNegativeButton(t("Cancel", "Reka"), null).show()
    }
}
