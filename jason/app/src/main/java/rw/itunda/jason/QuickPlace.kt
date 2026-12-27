package rw.itunda.jason

/* Saying how far places are and what to take to them. */

sealed interface PlaceAsk {
    data class Travel(val place: String, val minutes: Int) : PlaceAsk
    data class Bring(val place: String, val item: String) : PlaceAsk
    data class Items(val place: String) : PlaceAsk
    data class Clear(val place: String) : PlaceAsk
}

private const val PLEASE = "(?:\\s*(?:해)?\\s*(?:줘|줄래|주세요|놔|둬))?"
private val TRAVEL_KO = Regex("(.+?)까지(?:는)? ?(?:약 |한 )?((?:\\d{1,2} ?시간)? ?(?:\\d{1,3} ?분)?)(?: ?(?:정도|쯤))? ?(?:걸려|걸려요|걸림|걸린다)")
private val READY_KO = Regex("(?:나 )?(?:외출 )?준비(?:하는 ?데|에)(?:는)? ?(\\d{1,3}) ?분 ?(?:정도 )?(?:걸려|걸려요|필요해)")
private val ITEMS_KO = Regex("(.+?) ?준비물(?:은|이)?(?: ?(?:뭐야|뭐지|뭐 ?있어|알려$PLEASE|보여$PLEASE))?")
private val CLEAR_KO = Regex("(.+?) ?준비물(?:은|을|를)? ?(?:다 )?(?:지워|삭제|없애)$PLEASE")
private val BRING_KO = listOf(
    Regex("(.+?) ?(?:갈 ?때|할 ?때|때|에 ?갈 ?때)(?:는|에)? (.+?)(?:을|를)? ?(?:꼭 )?(?:챙겨야 ?(?:해|돼)|챙겨$PLEASE|챙기라고 ?(?:해|알려)$PLEASE|가져가야 ?(?:해|돼))"),
    Regex("(.+?) ?준비물(?:에|로)? (.+?)(?:을|를)? ?(?:추가|넣어|등록)$PLEASE"),
)
private val DAY_PREFIX = Regex("^(?:(?:오늘|내일|모레|[월화수목금토일]요일)(?:에)? )+")

private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
private val TRAVEL_EN = words("(?:it )?takes (?:me )?((?:about )?(?:\\d{1,2} hours? ?)?(?:\\d{1,3} (?:minutes?|mins?))?) to get to (?:the |my )?(.+)")
private val AWAY_EN = words("(?:the |my )?(.+?) is ((?:\\d{1,2} hours? ?)?(?:\\d{1,3} (?:minutes?|mins?))?) away")
private val READY_EN = words("(?:it )?takes me (\\d{1,3}) (?:minutes?|mins?) to get ready")
private val BRING_EN = words("(?:remind me to )?(?:please )?(?:bring|take) (?:my )?(.+?) (?:to|for) (?:the |my )?(.+)")
private val ITEMS_EN = words("what (?:do i|should i) (?:need to )?(?:bring|take) (?:to|for) (?:the |my )?(.+)")

/** Minutes to get ready, if that is what was said. */
internal fun readyIn(text: String): Int? =
    (READY_KO.matchEntire(text) ?: READY_EN.matchEntire(text))?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 5..180 }

/** [text] has no closing punctuation. */
internal fun quickPlace(text: String): PlaceAsk? {
    fun place(name: String) = name.replace(DAY_PREFIX, "").removeSuffix("에").trim()
    TRAVEL_KO.matchEntire(text)?.destructured?.let { (name, time) -> return minutesIn(time)?.let { PlaceAsk.Travel(place(name), it) } }
    TRAVEL_EN.matchEntire(text)?.destructured?.let { (time, name) -> return minutesIn(time)?.let { PlaceAsk.Travel(name, it) } }
    AWAY_EN.matchEntire(text)?.destructured?.let { (name, time) -> return minutesIn(time)?.let { PlaceAsk.Travel(name, it) } }
    CLEAR_KO.matchEntire(text)?.let { return PlaceAsk.Clear(place(it.groupValues[1])) }
    BRING_KO.firstNotNullOfOrNull { it.matchEntire(text) }?.destructured?.let { (name, item) ->
        return PlaceAsk.Bring(place(name), item.trim())
    }
    ITEMS_KO.matchEntire(text)?.let { return PlaceAsk.Items(place(it.groupValues[1])) }
    BRING_EN.matchEntire(text)?.destructured?.let { (item, name) -> return PlaceAsk.Bring(name, item) }
    ITEMS_EN.matchEntire(text)?.let { return PlaceAsk.Items(it.groupValues[1]) }
    return null
}
