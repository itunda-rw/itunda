package rw.itunda.jason

import java.time.LocalTime

/** "How long to X" or "show me the way to X". [from] is empty for where they are now. */
data class RouteAsk(
    val to: String,
    val from: String = "",
    val show: Boolean = false,
    val mode: By? = null,
    val train: Boolean = false,
    /** When they need to be there, for "when do I leave"; [day] is 0 today, 1 tomorrow, 2 the day after, null if unsaid. */
    val arrive: LocalTime? = null,
    val day: Int? = null,
)

private const val FROM_KO = "(?:(.+?)에서 )?"
private const val BY_KO = "((?:지하철로|전철로|지하철 타면|지하철 타고|지하철로 가면|걸어서|걸어가면|도보로|차로|차 타고|운전해서|택시로|택시 타면) )?"
private val LONG_KO = Regex("$FROM_KO(.+?)까지(?:는)? ?$BY_KO(?:(?:시간이 )?얼마나 ?(?:걸려|걸려요|걸릴까|걸리지|걸리니|멀어)|몇 ?분 ?(?:걸려|걸릴까|거리야))")
private val SHOW_KO = Regex("$FROM_KO(.+?)(?:까지|으?로)? ?$BY_KO(?:(?:가는 )?(?:길|경로) ?(?:을 )?(?:좀 )?(?:알려|보여|찾아|안내해) ?(?:줘|줄래|주세요)?|길찾기|어떻게 (?:가|가야 ?(?:해|돼))|가는 (?:길|법))")

private const val CLOCK_KO = "((?:(?:오전|오후|아침|낮|저녁|밤) ?)?(?:\\d{1,2}|열두|열한|열|한|두|세|네|다섯|여섯|일곱|여덟|아홉) ?시(?!간)(?: ?(?:반|\\d{1,2} ?분))?)"
private const val DAY_KO = "(?:(오늘|내일|모레) )?"
private const val NEED_KO = "(?:가려면|가려고 ?하는데|가야 ?(?:하는데|되는데|해|돼)|도착하려면|도착해야 ?(?:하는데|되는데|해|돼))"
private const val LEAVE_KO = "(?:[,.?]? ?(?:(?:집에서 )?(?:언제|몇 ?시에|몇 ?시쯤) ?(?:쯤 )?(?:나가|나서|출발)[가-힣 ]{0,8}))?"
/** "3시까지 서울역 가려면 언제 나가", and the same with the place first. */
private val TIME_FIRST_KO = Regex("$DAY_KO$CLOCK_KO(?:까지|에) $FROM_KO(.+?)(?:에|까지|으?로)? ?$NEED_KO$LEAVE_KO")
private val PLACE_FIRST_KO = Regex("$DAY_KO$FROM_KO(.+?)(?:에|까지)? $DAY_KO$CLOCK_KO(?:까지|에) ?$NEED_KO$LEAVE_KO")
private val LEAVE_EN = Regex(
    "(?:when|what time) (?:should|do) i (?:need to |have to )?leave (?:to (?:get to|be at|arrive at|reach)|for) (?:the )?(.+?) (?:by|at) " +
        "(\\d{1,2}(?::\\d\\d)? ?(?:a\\.?m\\.?|p\\.?m\\.?)?)( today| tomorrow)?",
    RegexOption.IGNORE_CASE,
)

private fun dayNumber(said: String) = when (said.trim().lowercase()) {
    "오늘", "today" -> 0
    "내일", "tomorrow" -> 1
    "모레" -> 2
    else -> null
}

private fun arriveAsk(text: String): RouteAsk? {
    fun ask(to: String, from: String, clock: String, day: String) =
        timeIn(clock)?.let { RouteAsk(to.trim(), here(from), arrive = it, day = dayNumber(day)) }
    TIME_FIRST_KO.matchEntire(text)?.destructured?.let { (day, clock, from, to) -> return ask(to, from, clock, day) }
    PLACE_FIRST_KO.matchEntire(text)?.destructured?.let { (day, from, to, later, clock) -> return ask(to, from, clock, day.ifEmpty { later }) }
    LEAVE_EN.matchEntire(text)?.destructured?.let { (to, clock, day) -> return ask(to, "", "at ${clock.lowercase()}", day) }
    return null
}

private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
private val LONG_EN = words("how (?:long|far)(?: is it| does it take| will it take)?(?: (?:for me )?to (walk|drive|get))? to (?:the )?(.+?)(?: from (.+?))?(?: (on foot|by car|by taxi|by subway|by train|by metro))?")
private val SHOW_EN = words("(?:(?:show me )?(?:the )?(?:directions|route|way) to|how (?:do|can) i get to|take me to|navigate to) (?:the )?(.+?)(?: from (.+?))?")

private fun mode(said: String) = when {
    said.isBlank() -> null
    Regex("걸|도보|walk|foot").containsMatchIn(said.lowercase()) -> By.Walk
    Regex("차|운전|택시|drive|car|taxi").containsMatchIn(said.lowercase()) -> By.Drive
    else -> null
}

private fun train(said: String) = Regex("지하철|전철|subway|train|metro").containsMatchIn(said.lowercase())

private fun here(name: String) = name.trim().takeUnless { it.lowercase() in setOf("여기", "지금", "현재 위치", "내 위치", "here", "my location") }.orEmpty()

fun routeAsk(said: String): RouteAsk? {
    val text = said.trim().trimEnd('.', '!', '?', '？', '~', ' ')
    arriveAsk(text)?.let { return it }
    LONG_KO.matchEntire(text)?.destructured?.let { (from, to, by) -> return RouteAsk(to.trim(), here(from), mode = mode(by), train = train(by)) }
    SHOW_KO.matchEntire(text)?.destructured?.let { (from, to, by) -> return RouteAsk(to.trim(), here(from), true, mode(by), train(by)) }
    LONG_EN.matchEntire(text)?.destructured?.let { (verb, to, from, by) -> return RouteAsk(to.trim(), here(from), mode = mode(by.ifEmpty { verb }), train = train(by)) }
    SHOW_EN.matchEntire(text)?.destructured?.let { (to, from) -> return RouteAsk(to.trim(), here(from), show = true) }
    return null
}
