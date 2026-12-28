package rw.itunda.jason

/** "근처 카페": a kind of place around them. */
data class Around(val label: String, val kinds: Set<String>)

private val SORTS = listOf(
    Triple("카페|커피숍|커피집|cafes?|coffee ?shops?|coffee", "카페", setOf("cafe")),
    Triple("맛집|식당|음식점|밥집|restaurants?|food", "식당", setOf("restaurant", "fast_food", "food_court")),
    Triple("약국|pharmacy|pharmacies|drugstore", "약국", setOf("pharmacy", "chemist")),
    Triple("편의점|convenience stores?", "편의점", setOf("convenience")),
    Triple("지하철역|지하철|전철역|subway stations?|subway|metro", "지하철역", setOf("station")),
    Triple("병원|의원|hospitals?|clinics?", "병원", setOf("hospital", "clinic", "doctors")),
    Triple("은행|banks?", "은행", setOf("bank")),
    Triple("atm", "ATM", setOf("atm")),
    Triple("마트|슈퍼|supermarkets?", "마트", setOf("supermarket")),
    Triple("빵집|베이커리|baker(?:y|ies)", "빵집", setOf("bakery")),
    Triple("주유소|gas stations?|petrol stations?", "주유소", setOf("fuel")),
    Triple("공원|parks?", "공원", setOf("park")),
)

private const val ASK = "(?: ?(?:좀 )?(?:어디(?:야| 있어| ?있지)?|있어|알려 ?줘|찾아 ?줘|보여 ?줘|추천해 ?줘))?"

private val ASKS = SORTS.map { (words, label, kinds) ->
    listOf(
        Regex("(?:이 )?(?:근처|주변|가까운)(?:에|의)? ?(?:있는 )?(?:$words)$ASK", RegexOption.IGNORE_CASE),
        Regex("(?:find |show me |where(?: is|'s| are)? )?(?:the |a |any )?(?:nearest |closest )(?:$words)", RegexOption.IGNORE_CASE),
        Regex("(?:find |show me |where(?: is|'s| are)? )?(?:the |a |any |some )?(?:$words) (?:near me|nearby|around here)", RegexOption.IGNORE_CASE),
    ) to Around(label, kinds)
}

fun nearbyAsk(said: String): Around? {
    val text = said.trim().trimEnd('.', '!', '?', '？', '~', ' ')
    return ASKS.firstOrNull { (patterns, _) -> patterns.any { it.matches(text) } }?.second
}
