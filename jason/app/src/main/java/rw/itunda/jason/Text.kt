package rw.itunda.jason

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private val STAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT)

/** Parses the model's "yyyy-MM-dd HH:mm" (a 'T' separator is also accepted). Null if invalid. */
fun parseStamp(s: String): LocalDateTime? =
    runCatching { LocalDateTime.parse(s.trim().replace('T', ' ').take(16), STAMP) }.getOrNull()

private val THINK = Regex("<think>.*?(</think>|$)", RegexOption.DOT_MATCHES_ALL)

/** Hides the reasoning block some models print before answering. */
fun visibleText(raw: String): String = raw.replace(THINK, "").trimStart()

/** A reply as it should be read and spoken: no reasoning block and no markdown marks. */
fun plain(raw: String): String = visibleText(raw).replace("**", "").replace(Regex("(?m)^#+ |`"), "").trim()

/** A sentence promising something he cannot do: there is no internet, and nothing happens later. */
private val EMPTY_PROMISE = Regex(
    "[^.!?。！？\\n]*(?:(?:찾아|알아|검색해) ?(?:서 ?)?(?:볼게|볼 ?게|줄게|드릴게|올게)|보내 ?(?:줄게|드릴게)|" +
        "\\bI(?:'ll| will|’ll) (?:go )?(?:search|send|find|look (?:it|that|this|them) up|look up)\\b)[^.!?。！？\\n]*[.!?。！？]*",
    RegexOption.IGNORE_CASE,
)

/** Takes out promises to go and find or send something. */
fun honest(text: String): String = text.replace(EMPTY_PROMISE, "").trim()

fun cannotDoThat(korean: Boolean): String =
    if (korean) "그건 내가 찾아 주거나 보내 줄 수가 없어. 아는 선에서는 얘기해 줄 수 있어."
    else "I can't look that up or send it to you. I can only tell you what I already know."

/** Korean if a good part of the sentence is Hangul, otherwise English. */
fun languageOf(sentence: String): String {
    val hangul = sentence.count { it in '가'..'힣' }
    val latin = sentence.count { it in 'a'..'z' || it in 'A'..'Z' }
    return if (hangul > 0 && hangul * 2 >= latin) "ko" else "en"
}
