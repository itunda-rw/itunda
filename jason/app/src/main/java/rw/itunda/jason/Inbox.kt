package rw.itunda.jason

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A written message, and the piece of an earlier one it answers, if any. */
data class Note(val text: String, val quote: String? = null, val quoteMine: Boolean = false, val photo: String? = null)

/** Long enough to type the next message, short enough not to feel ignored. */
private const val PAUSE = 1800L

/**
 * People send several messages in a row, so Jason waits for a pause and reads them together.
 * [ready] says whether he can take messages now; [free] whether he has no question waiting.
 */
class Inbox(
    private val scope: CoroutineScope,
    private val ready: () -> Boolean,
    private val free: () -> Boolean,
    private val read: (List<Note>) -> Unit,
) {
    private val fresh = mutableListOf<Note>()
    private val later = mutableListOf<Note>()
    private var timer: Job? = null

    fun add(note: Note, pause: Long = PAUSE) {
        fresh += note
        after(pause)
    }

    /** Still typing: give them time to finish. */
    fun typing() {
        if (fresh.isNotEmpty()) after(PAUSE)
    }

    /** Held back until what he is doing now is finished. */
    fun defer(notes: List<Note>) {
        later += notes
    }

    /** Something finished, so there may be a message to get to. */
    fun poke() {
        if (fresh.isNotEmpty() || later.isNotEmpty()) after(300)
    }

    private fun after(millis: Long) {
        timer?.cancel()
        timer = scope.launch {
            delay(millis)
            if (!ready()) return@launch
            val from = when {
                fresh.isNotEmpty() -> fresh
                free() -> later
                else -> return@launch
            }
            val notes = from.toList()
            from.clear()
            if (notes.isNotEmpty()) read(notes)
        }
    }
}
