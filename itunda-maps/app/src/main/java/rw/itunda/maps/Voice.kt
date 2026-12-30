package rw.itunda.maps

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** The phone's own reading voice. Silent in Kinyarwanda on a phone that has no Kinyarwanda voice. */
class Voice(context: Context) {
    private var ready = false
    private var waiting: String? = null
    private val engine: TextToSpeech = TextToSpeech(context) { status ->
        ready = status == TextToSpeech.SUCCESS
        waiting?.let { say(it) }
        waiting = null
    }

    fun say(words: String) {
        if (!ready) {
            waiting = words
            return
        }
        val locale = if (Lang.rw) Locale("rw") else Locale.ENGLISH
        if (engine.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return
        engine.language = locale
        engine.speak(words, TextToSpeech.QUEUE_ADD, null, words)
    }

    fun stop() {
        waiting = null
        engine.stop()
    }

    fun close() = engine.shutdown()
}
