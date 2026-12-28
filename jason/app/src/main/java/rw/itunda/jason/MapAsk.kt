package rw.itunda.jason

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val WHERE = listOf(
    Regex("(.+?) ?지도(?:에서|로)? ?(?:보여|찾아|열어) ?(?:줘|줄래)?"),
    Regex("(.+?) ?(?:어디야|어디 ?있어|어딨어|위치 ?(?:알려|보여) ?줘?|어떻게 생겼는지 지도)"),
    Regex("(?:show|find) (.+?) on (?:the )?map", RegexOption.IGNORE_CASE),
    Regex("where(?: is|'s) (.+)", RegexOption.IGNORE_CASE),
)
private val JUST_MAP = Regex("(?:내 )?지도(?: ?(?:보여|열어|켜) ?(?:줘|줄래)?)?|(?:open |show )?(?:me )?(?:the )?map", RegexOption.IGNORE_CASE)

/** The place they want to see on the map; empty for just the map; null for anything else. */
fun mapAsk(said: String): String? {
    val text = said.trim().trimEnd('.', '!', '?', '~', ' ')
    if (JUST_MAP.matches(text)) return ""
    // "너 어디야?" and "내 지갑 어디 있지" are talk, not places.
    if (Regex("^(너|넌|나|난|내|우리|are |i |you )").containsMatchIn(text.lowercase())) return null
    return WHERE.firstNotNullOfOrNull { it.matchEntire(text)?.groupValues?.get(1)?.trim() }?.takeIf { it.length >= 2 }
}

/** Opens the map for [query], or calls [unknown] when there is no such place on it. */
fun showOnMap(context: Context, scope: CoroutineScope, query: String, korean: Boolean, say: (String) -> Unit, unknown: () -> Unit) {
    if (!MapStore.ready(context)) {
        MapActivity.open(context)
        return say(if (korean) "먼저 지도를 받아야 해. 지도 화면에서 '받기'를 눌러줘." else "I need the map first. Tap Download on the map screen.")
    }
    if (query.isEmpty()) {
        MapActivity.open(context)
        return say(if (korean) "지도 열었어." else "Here's the map.")
    }
    scope.launch {
        val spot = withContext(Dispatchers.IO) { PlaceSearch.find(context, query).firstOrNull() ?: query.removeSuffix("역").takeIf { it != query }?.let { PlaceSearch.find(context, it).firstOrNull() } } ?: return@launch unknown()
        MapActivity.open(context, spot)
        say(if (korean) "${spot.name}, 지도에 표시했어." else "Here's ${spot.name} on the map.")
    }
}
