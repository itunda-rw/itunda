package rw.itunda.jason

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The conversation as a list of messages, kept in the app's private storage. */
class ChatLog(context: Context) {
    private val prefs = context.getSharedPreferences("chat", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): JSONArray = JSONArray(prefs.getString("messages", "[]"))

    @Synchronized
    fun add(mine: Boolean, text: String) {
        if (text.isBlank()) return
        val old = all()
        val kept = JSONArray()
        for (i in maxOf(0, old.length() - 39) until old.length()) kept.put(old.get(i))
        kept.put(JSONObject().put("me", mine).put("text", text.take(600)).put("at", System.currentTimeMillis()))
        prefs.edit().putString("messages", kept.toString()).apply()
    }

    fun clear() = prefs.edit().remove("messages").apply()

    /** A reply typed into a notification while Jason was closed, to answer when he opens. */
    var waiting: String?
        get() = prefs.getString("waiting", null)
        set(value) = prefs.edit().putString("waiting", value).apply()
}
