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
