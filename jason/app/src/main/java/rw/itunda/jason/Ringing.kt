package rw.itunda.jason

import android.content.Context

/**
 * A call of his that was just picked up, handed from the ringing screen to the conversation. It is
 * kept in private storage, so that no other app can make Jason open the microphone this way.
 */
data class Ringing(val words: String, val about: String, val korean: Boolean, val at: Long = System.currentTimeMillis()) {
    fun keep(context: Context) {
        store(context).edit().putString("words", words).putString("about", about)
            .putBoolean("korean", korean).putLong("at", at).commit()
    }

    companion object {
        private fun store(context: Context) = context.getSharedPreferences("ringing", Context.MODE_PRIVATE)

        /** Once only, and not an old one. */
        fun take(context: Context): Ringing? {
            val saved = store(context)
            val words = saved.getString("words", null) ?: return null
            val found = Ringing(words, saved.getString("about", "")!!, saved.getBoolean("korean", false), saved.getLong("at", 0))
            saved.edit().clear().commit()
            return found.takeIf { System.currentTimeMillis() - it.at < 30_000 }
        }
    }
}
