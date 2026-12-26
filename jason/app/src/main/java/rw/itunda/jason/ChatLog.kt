package rw.itunda.jason

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

private const val KEPT = 200

/**
 * Written messages only, like a messaging app: what was typed and what Jason wrote. Kept in the app's private storage.
 */
class ChatLog(private val context: Context) {
    private val prefs = context.getSharedPreferences("chat", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): JSONArray = JSONArray(prefs.getString("written", "[]"))

    @Synchronized
    fun add(mine: Boolean, text: String, quote: String? = null, quoteMine: Boolean = false) {
        if (text.isBlank()) return
        val old = all()
        val kept = JSONArray()
        for (i in maxOf(0, old.length() - KEPT + 1) until old.length()) kept.put(old.get(i))
        val message = JSONObject().put("me", mine).put("text", text.take(600)).put("at", System.currentTimeMillis())
        if (quote != null) message.put("quote", quote.take(200)).put("quoteMine", quoteMine)
        kept.put(message)
        prefs.edit().putString("written", kept.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove("written").apply()
        File(context.filesDir, "photos").deleteRecursively()
    }

    /** A reply typed into a notification while Jason was closed, to answer when he opens. */
    var waiting: String?
        get() = prefs.getString("waiting", null)
        set(value) = prefs.edit().putString("waiting", value).apply()
}
