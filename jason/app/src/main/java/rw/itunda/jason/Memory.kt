package rw.itunda.jason

import android.content.Context
import org.json.JSONArray

/** Open to-dos and things Jason was told to remember. Stays in the app's private storage. */
class Memory(context: Context) {
    private val prefs = context.getSharedPreferences("memory", Context.MODE_PRIVATE)

    val tasks: List<String> get() = read("tasks")
    val facts: List<String> get() = read("facts")

    fun addTask(text: String) = add("tasks", text)
    fun remember(text: String) = add("facts", text)
    fun removeTask(text: String) = write("tasks", tasks - text)
    fun forget(text: String) = write("facts", facts - text)

    /** Removes the one task matching [part]. Returns it, or null if none or several match. */
    fun completeTask(part: String): String? {
        if (part.isBlank()) return null
        val match = tasks.filter { it.contains(part.trim(), ignoreCase = true) }.singleOrNull() ?: return null
        removeTask(match)
        return match
    }

    private fun add(key: String, text: String) {
        val clean = text.trim().replace('\n', ' ').take(120)
        if (clean.isNotEmpty() && clean !in read(key)) write(key, (read(key) + clean).takeLast(50))
    }

    private fun read(key: String): List<String> {
        val array = JSONArray(prefs.getString(key, "[]"))
        return List(array.length()) { array.getString(it) }
    }

    private fun write(key: String, items: List<String>) =
        prefs.edit().putString(key, JSONArray(items).toString()).apply()
}
