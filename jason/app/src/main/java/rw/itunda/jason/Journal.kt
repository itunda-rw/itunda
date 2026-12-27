package rw.itunda.jason

import android.content.Context
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject

/** Something coming up that a friend would ask about afterwards. */
data class FollowUp(val topic: String, val due: LocalDateTime)

private val TOPICS = listOf(
    "발표", "시험", "면접", "회의", "미팅", "소개팅", "데이트", "병원", "여행",
    "presentation", "exam", "test", "interview", "meeting", "appointment", "trip",
)
private val JUST_ASKING = Regex("몇 ?시|언제|일정|있어\\?|있나|있니|^(what|when|do i|is there|am i)\\b|취소|cancel")

/** "내일 발표가 있어" is worth asking about later; "what meetings do I have today" is not. */
fun followUpIn(said: String, now: LocalDateTime): FollowUp? {
    val text = said.lowercase().trim().replace('’', '\'')
    if (JUST_ASKING.containsMatchIn(text)) return null
    val topic = TOPICS.firstOrNull {
        if (it.first() in 'a'..'z') Regex("\\b$it\\b").containsMatchIn(text) else it in text
    } ?: return null
    val day = dayIn(text, now.toLocalDate()) ?: return null
    // An hour after it starts, or in the evening when no time was said.
    val due = timeIn(text)?.let { day.atTime(it).plusHours(1) } ?: day.atTime(18, 0)
    return FollowUp(topic, if (due > now) due else now.plusHours(3))
}

fun howDidItGo(topic: String): String =
    if (topic.first() in 'a'..'z') "How did the $topic go?" else "저번에 말한 $topic, 어땠어?"

/** What was said lately and what to ask about. Stays in the app's private storage. */
class Journal(context: Context) {
    private val prefs = context.getSharedPreferences("journal", Context.MODE_PRIVATE)

    fun record(said: String, replied: String, now: LocalDateTime) {
        val entry = JSONObject().put("at", now.toString()).put("said", short(said)).put("replied", short(replied))
        write("talk", (read("talk") + entry).takeLast(20))
    }

    /** The last few exchanges, so that a new chat carries on from the old one. */
    fun recent(now: LocalDateTime): String = read("talk")
        .filter { LocalDateTime.parse(it.getString("at")) > now.minusDays(3) }
        .takeLast(4)
        .joinToString("\n") {
            "${it.getString("at").take(10)} they said: ${it.getString("said")} / you said: ${it.getString("replied")}"
        }

    fun notice(said: String, now: LocalDateTime) {
        val found = followUpIn(said, now) ?: return
        val others = read("later").filterNot {
            it.getString("topic") == found.topic &&
                LocalDateTime.parse(it.getString("due")).toLocalDate() == found.due.toLocalDate()
        }
        write("later", (others + JSONObject().put("topic", found.topic).put("due", found.due.toString())).takeLast(10))
    }

    /** A question whose time has come, asked only once. Old ones are dropped. */
    fun takeDue(now: LocalDateTime): String? {
        val waiting = read("later").filter { LocalDateTime.parse(it.getString("due")) > now.minusDays(3) }
        val due = waiting.firstOrNull { LocalDateTime.parse(it.getString("due")) <= now }
        write("later", waiting.filter { it !== due })
        return due?.let { howDidItGo(it.getString("topic")) }
    }

    /** He asked about [title] on his own: remember the question, and do not ask about it twice. */
    fun asked(question: String, title: String, now: LocalDateTime) {
        record("(nothing yet)", question, now)
        write("later", read("later").filterNot { it.getString("topic") in title.lowercase() })
        prefs.edit().putBoolean("fresh", true).apply()
    }

    /** True once after he has started a subject, so that the next chat is told about it. */
    fun takeFresh(): Boolean = prefs.getBoolean("fresh", false).also { if (it) prefs.edit().remove("fresh").apply() }

    fun clear() = prefs.edit().clear().apply()

    private fun short(text: String) = text.trim().replace('\n', ' ').take(90)

    private fun read(key: String): List<JSONObject> {
        val array = JSONArray(prefs.getString(key, "[]"))
        return List(array.length()) { array.getJSONObject(it) }
    }

    private fun write(key: String, items: List<JSONObject>) =
        prefs.edit().putString(key, JSONArray(items).toString()).apply()
}
