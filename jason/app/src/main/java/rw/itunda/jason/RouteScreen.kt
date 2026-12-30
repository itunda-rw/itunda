package rw.itunda.jason

import android.graphics.Color
import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** What the directions screen asks the map to do once it closes. */
class RouteActions(
    val showWay: (to: Spot, way: Way, by: By) -> Unit,
    val showTrip: (to: Spot, trip: Trip) -> Unit,
    val guide: (Spot, By) -> Unit,
    val ride: (Trip) -> Unit,
)

private const val BUS = 3

/**
 * 길찾기: a start and a destination that can be changed or swapped, and the way there by train, bus, car
 * and foot side by side. A null [from] means where they are now, which is [here].
 */
class RouteScreen(
    context: Context,
    private val looks: MapLooks,
    private val here: Pair<Double, Double>?,
    private var to: Spot?,
    private val actions: RouteActions,
) : Dialog(context, android.R.style.Theme_Material_Light_NoActionBar) {
    private var from: Spot? = null
    private var ways: Map<By, Way> = emptyMap()
    private var trips: List<Trip> = emptyList()
    private var buses: List<Trip> = emptyList()
    /** For the tests. */
    internal val firstBus get() = buses.firstOrNull()
    private var rail: List<Journey> = emptyList()
    private var tab = 0
    /** The time they chose; null for now. It is when to set off, or with [arriving] when to be there. */
    private var leaving: java.time.LocalDateTime? = null
    private var arriving = false
    /** With an arrival time, when each tab's way has to set off; a tab is missing if it can no longer make it. */
    private var departs: Map<Int, java.time.LocalDateTime> = emptyMap()
    private fun setOff() = departs[tab] ?: leaving?.takeUnless { arriving } ?: java.time.LocalDateTime.now()
    private var asked = 0
    /** The tab to come back to once the ways are worked out again. */
    private var keep: Int? = null
    private var editing: Boolean? = null
    private val paper = looks.card or 0xFF000000.toInt()
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(paper) }
    private val clock = SimpleDateFormat("a h:mm", Locale.KOREAN)

    /** For the tests: true once the ways have been worked out. */
    internal var worked = false

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawable(ColorDrawable(paper))
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContentView(body)
        window?.let { keepClearOfBars(it, body, paper, !looks.dark) }
        if (to == null) edit(false) else work()
    }

    private fun text(words: String, size: Float, color: Int = looks.text, bold: Boolean = false) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
        paint.isFakeBoldText = bold
    }

    private fun button(words: String, main: Boolean = false, tap: () -> Unit) =
        looks.pill(words, 15f, if (main) looks.accent else looks.soft, if (main) looks.onAccent else looks.text)
            .apply { elevation = 0f; setOnClickListener { tap() } }

    private fun LinearLayout.line(view: View, top: Int = 0, side: Int = 0) =
        addView(view, LinearLayout.LayoutParams(-1, -2).apply { setMargins(looks.dp(side), looks.dp(top), looks.dp(side), 0) })

    private fun name(spot: Spot?) = spot?.name ?: "현재 위치"

    private fun work() {
        val goal = to ?: return draw()
        val start = from?.let { it.lat to it.lon } ?: here
        ways = emptyMap()
        trips = emptyList()
        buses = emptyList()
        rail = emptyList()
        departs = emptyMap()
        worked = false
        val mine = ++asked
        draw()
        if (start == null) return
        val chosen = leaving
        if (arriving && chosen != null) return arriveBy(goal, start, chosen, mine)
        val time = chosen ?: java.time.LocalDateTime.now()
        thread {
            val found = runCatching {
                val router = Directions.router(context)
                By.entries.mapNotNull { by -> router?.route(start.first, start.second, goal.lat, goal.lon, by)?.let { by to if (by == By.Drive) Traffic.slowed(context, it, start, time) else it } }.toMap()
            }.getOrDefault(emptyMap())
            val long = runCatching { Trains.journeys(context, start.first, start.second, goal.lat, goal.lon, time) }.getOrDefault(emptyList())
            val metro = runCatching { Transit.subway(context)?.ways(context, start.first, start.second, goal.lat, goal.lon, time) }.getOrNull().orEmpty()
            val bus = runCatching { BusData.bus(context)?.journeys(start.first, start.second, goal.lat, goal.lon, time) }.getOrNull().orEmpty()
            val mixed = runCatching {
                val lines = BusData.bus(context)!!
                val alone = (metro + bus).minOfOrNull { it.door } ?: Double.MAX_VALUE
                Mixed.find(lines, Transit.subway(context)!!, Timetable.of(context), start.first, start.second, goal.lat, goal.lon, time, alone)
            }.getOrDefault(emptyList())
            body.post {
                if (mine != asked) return@post
                show(found, long, metro, bus + mixed)
            }
        }
    }

    private fun show(found: Map<By, Way>, long: List<Journey>, metro: List<Trip>, bus: List<Trip>) {
        buses = bus.sortedBy { it.door }
        ways = found
        rail = long
        trips = metro.filter { trip -> found[By.Walk]?.let { it.seconds > trip.door } ?: true }
        worked = true
        val walk = found[By.Walk]
        tab = keep ?: if (walk != null && walk.seconds <= 20 * 60) 2 else if (trips.isNotEmpty() || rail.isNotEmpty()) 0 else if (buses.isNotEmpty()) BUS else 1
        keep = null
        draw()
    }

    /** Every way there by [by], each setting off as late as it can; one that cannot make it is timed from now. */
    private fun arriveBy(goal: Spot, start: Pair<Double, Double>, by: java.time.LocalDateTime, mine: Int) {
        thread {
            val now = java.time.LocalDateTime.now()
            val off = HashMap<Int, java.time.LocalDateTime>()
            val found = runCatching {
                val router = Directions.router(context)
                By.entries.mapNotNull { how ->
                    var way = router?.route(start.first, start.second, goal.lat, goal.lon, how) ?: return@mapNotNull null
                    if (how == By.Drive) way = Traffic.slowed(context, way, start, by.minusSeconds(way.seconds.toLong()))
                    val at = by.minusSeconds(way.seconds.toLong())
                    if (at >= now) off[if (how == By.Drive) 1 else 2] = at
                    how to way
                }.toMap()
            }.getOrDefault(emptyMap())
            val long = runCatching { listOfNotNull(Trains.arrivingBy(context, start.first, start.second, goal.lat, goal.lon, by, now)) }.getOrDefault(emptyList())
            val metro = runCatching {
                fun ways(at: java.time.LocalDateTime) = Transit.subway(context)?.ways(context, start.first, start.second, goal.lat, goal.lon, at).orEmpty()
                val at = latestStart(by, now) { t -> ways(t).filterNot { trainsOver(it) }.minOfOrNull { it.seconds } }
                if (at != null) off[0] = at
                inTime(ways(at ?: now), at, by)
            }.getOrDefault(emptyList())
            long.firstOrNull()?.let { off[0] = it.leave }
            val bus = runCatching {
                val lines = BusData.bus(context)!!
                fun ways(at: java.time.LocalDateTime) = lines.journeys(start.first, start.second, goal.lat, goal.lon, at)
                val at = latestStart(by, now) { t -> ways(t).minOfOrNull { it.seconds } }
                if (at != null) off[BUS] = at
                val from = at ?: now
                val buses = ways(from)
                val mixed = runCatching {
                    val alone = (metro + buses).minOfOrNull { it.door } ?: Double.MAX_VALUE
                    Mixed.find(lines, Transit.subway(context)!!, Timetable.of(context), start.first, start.second, goal.lat, goal.lon, from, alone)
                }.getOrDefault(emptyList())
                inTime(buses + mixed, at, by)
            }.getOrDefault(emptyList())
            body.post {
                if (mine != asked) return@post
                departs = off
                show(found, long, metro, bus)
            }
        }
    }

    /** Only the ways that, set out on at [off], are there [by] then; all of them when none can be. */
    private fun inTime(ways: List<Trip>, off: java.time.LocalDateTime?, by: java.time.LocalDateTime) =
        if (off == null) ways else ways.filter { off.plusSeconds(it.seconds.toLong()) <= by }

    /** "To be there by 15:00, leave at 13:54", or that it is too late for that. */
    private fun whenToLeave(): String? {
        val by = leaving?.takeIf { arriving } ?: return null
        val hour = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        val off = departs[tab] ?: return "${by.format(hour)}까지는 늦어. 지금 출발하는 길을 보여줄게."
        // A train or bus still some minutes off need not be left for yet.
        val first = when (tab) { 0 -> trips.takeIf { rail.isEmpty() }?.firstOrNull(); BUS -> buses.firstOrNull(); else -> null }
        val at = off.plusSeconds(first?.hold?.toLong() ?: 0)
        return "${by.format(hour)}까지 가려면 ${at.format(hour)}에 출발해."
    }

    internal fun leaveAt(time: java.time.LocalDateTime?, arrival: Boolean = false) {
        keep = tab
        leaving = time
        arriving = arrival && time != null
        work()
    }

    internal fun choose(chosen: Int) {
        tab = chosen
        draw()
    }

    private fun draw() {
        if (editing != null) return
        body.removeAllViews()
        body.line(ends(), 10, 12)
        val start = from?.let { it.lat to it.lon } ?: here
        val note = when {
            to == null -> "도착지를 골라줘."
            start == null -> "지금 위치를 아직 몰라. 출발지를 눌러서 골라줘."
            !worked -> "가는 길 찾는 중…"
            else -> null
        }
        if (note != null) {
            val face = if (note.endsWith("…")) "face-think" else "face-worried"
            return body.line(text("", 15f, looks.faint).apply { text = Art.lead(context, face, note, 24) }, 24, 20)
        }

        val tabs = LinearLayout(context)
        // Train, bus, car, walk; the bus keeps the last number so that the others stay as they were.
        val times = listOf(
            Triple(0, "transit", rail.firstOrNull()?.seconds ?: trips.firstOrNull()?.door),
            Triple(BUS, "", buses.firstOrNull()?.door),
            Triple(1, "line-mcar", ways[By.Drive]?.seconds),
            Triple(2, "line-mwalk", ways[By.Walk]?.seconds),
        )
        times.forEach { (i, icon, seconds) ->
            val words = seconds?.let { duration(it, true) } ?: "–"
            val chip = button("", i == tab) { choose(i) }.apply {
                text = if (icon.isEmpty()) "버스 $words" else Art.lead(context, icon, words, 15)
                textSize = 11.5f
                maxLines = 1
                setPadding(looks.dp(4), looks.dp(10), looks.dp(4), looks.dp(10))
                minWidth = 0
                minimumWidth = 0
            }
            // As wide as its words, then the spare room shared, so a long time is not cut short.
            tabs.addView(chip, LinearLayout.LayoutParams(-2, -2, 1f).apply { marginEnd = looks.dp(4) })
        }
        body.line(tabs, 12, 12)
        // Walkers take as long at any hour, so only the other ways offer the choice.
        // Walking takes as long at any hour, but when to set off still depends on the arrival.
        body.line(departureRow(context, looks, leaving, arriving, ::leaveAt), 8, 12)
        whenToLeave()?.let { body.line(text(it, 16f, looks.accent, true), 10, 20) }
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        when (tab) {
            0 -> byTrain(list)
            BUS -> byBus(list)
            1 -> byRoad(list, By.Drive, "서울 근처는 그 시간대 평소 교통을 반영했어. 실시간 상황·신호는 몰라.")
            else -> byRoad(list, By.Walk, "걷는 속도로 어림한 시간이야.")
        }
        body.addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = looks.dp(10) })
    }

    /** The two ends of the journey, with a button to swap them. */
    private fun ends(): LinearLayout {
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(button("‹") { dismiss() })
        val fields = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; background = looks.rounded(looks.soft, 14) }
        listOf(name(from) to true, (to?.name ?: "도착지 입력") to false).forEach { (words, origin) ->
            val field = text("", 16f).apply {
                text = Art.lead(context, "line-pin", words, 18, if (origin) 0xFF2FA57C.toInt() else 0xFFE8545B.toInt())
                setPadding(looks.dp(14), looks.dp(11), looks.dp(14), looks.dp(11))
                maxLines = 1
                setOnClickListener { edit(origin) }
            }
            fields.line(field)
        }
        row.addView(fields, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = looks.dp(8); marginEnd = looks.dp(8) })
        row.addView(button("⇅") { swap() })
        return row
    }

    private fun swap() {
        // "Where they are now" becomes a real point once it is the destination.
        val newFrom = to
        val newTo = from ?: here?.let { Spot("현재 위치", "", "", it.first, it.second) } ?: return
        from = newFrom
        to = newTo
        work()
    }

    /** Choosing one end: type a name, or take a saved or recent place. */
    internal fun edit(origin: Boolean) {
        editing = origin
        body.removeAllViews()
        val results = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val input = EditText(context).apply {
            hint = if (origin) "출발지 검색" else "도착지 검색"
            setHintTextColor(looks.faint)
            setTextColor(looks.text)
            textSize = 16f
            setSingleLine()
            background = looks.rounded(looks.soft, 14)
            setPadding(looks.dp(14), looks.dp(12), looks.dp(14), looks.dp(12))
        }
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(button("‹") { done(null, false) })
        top.addView(input, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = looks.dp(8) })
        body.line(top, 10, 12)
        body.addView(ScrollView(context).apply { addView(results) }, LinearLayout.LayoutParams(-1, 0, 1f))

        fun row(words: CharSequence, more: String, pick: () -> Unit) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(looks.dp(20), looks.dp(12), looks.dp(20), looks.dp(12))
                setOnClickListener { pick() }
            }
            item.line(text("", 16f).apply { text = words })
            if (more.isNotEmpty()) item.line(text(more, 13f, looks.faint), 2)
            results.line(item)
        }
        fun remembered() {
            results.removeAllViews()
            if (origin && here != null) row(Art.lead(context, "line-pin", "현재 위치"), "") { done(null, true) }
            SavedPlaces.all(context).forEach { (tag, spot) -> row(Art.lead(context, SavedPlaces.art(tag), spot.name), kindName(spot.kind)) { done(spot, true) } }
            SavedPlaces.recent(context).forEach { spot -> row(Art.lead(context, "clock", spot.name), kindName(spot.kind)) { done(spot, true) } }
        }
        remembered()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val wanted = s.toString()
                if (wanted.isBlank()) return remembered()
                thread {
                    val found = runCatching { PlaceSearch.find(context, wanted, here) }.getOrDefault(emptyList())
                    body.post {
                        if (wanted != input.text.toString()) return@post
                        results.removeAllViews()
                        found.take(20).forEach { spot ->
                            val far = here?.let { MapActivity.distance(PlaceSearch.meters(it.first, it.second, spot.lat, spot.lon)) }
                            val more = listOfNotNull(kindName(spot.kind).ifEmpty { null }, far).joinToString(" · ")
                            row(spot.name, more) { SavedPlaces.looked(context, spot); done(spot, true) }
                        }
                    }
                }
            }
        })
        input.requestFocus()
        input.post { context.getSystemService(InputMethodManager::class.java).showSoftInput(input, 0) }
    }

    /** Leaves the search, keeping [spot] when one was [picked]. */
    private fun done(spot: Spot?, picked: Boolean) {
        val origin = editing ?: return
        editing = null
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(body.windowToken, 0)
        if (picked) {
            if (origin) from = spot else to = spot
            work()
        } else if (to == null) {
            dismiss()
        } else {
            draw()
        }
    }

    @Deprecated("Back closes the search first.")
    override fun onBackPressed() {
        if (editing != null) done(null, false) else dismiss()
    }

    private fun card(list: LinearLayout, content: LinearLayout.() -> Unit) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = looks.rounded(looks.soft and 0x99FFFFFF.toInt(), 18)
            setPadding(looks.dp(16), looks.dp(14), looks.dp(16), looks.dp(14))
        }
        card.content()
        list.line(card, 8, 12)
    }

    private fun arrives(seconds: Double): String {
        val from = setOff().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return clock.format(Date(from + (seconds * 1000).toLong()))
    }

    private fun byTrain(list: LinearLayout) {
        val goal = to ?: return
        rail.forEachIndexed { i, journey -> card(list) { journeyCard(this, journey, i) } }
        if (rail.isNotEmpty()) list.line(text("KTX·일반열차 시간표 기준이야. 좌석과 지연은 몰라. 역까지 가는 시간은 어림이야.", 12f, looks.faint), 12, 20)
        if (rail.isNotEmpty() && trips.isEmpty()) return
        if (trips.isEmpty()) return list.line(text("지하철로 가는 길이 없어. 버스는 아직 못 찾아.", 15f, looks.faint), 16, 20)
        trips.forEachIndexed { i, trip ->
            card(list) {
                val open = View.OnClickListener { details(i, trips) }
                setOnClickListener(open)
                line(text(if (i == 0) "최적" else "최소환승", 13f, looks.accent, true))
                line(text(duration(trip.door, true), 28f, bold = true), 2)
                val cost = fare(trip)?.let { "  ·  약 ${"%,d".format(it)}원" }.orEmpty()
                line(text("${arrives(trip.hold)} – ${arrives(trip.seconds)}$cost", 14f, looks.faint))
                if (trainsOver(trip)) line(text(OVER, 13f, Color.rgb(229, 72, 77), true), 2)
                else if (trip.hold >= 60 && leaving == null) line(text(leaveWords(trip), 13f, looks.accent), 2)
                line(TripBar(context, looks, trip), 12)
                val changes = if (trip.rides.size == 1) "직통" else "환승 ${trip.rides.size - 1}번"
                line(text("${trip.rides.first().stops.first().name}역 승차  ·  $changes  ·  자세히 ›", 14f, looks.faint), 12)
            }
        }
        list.line(text(if (trips.all { trip -> trip.rides.all { it.scheduled } }) "열차 시간표 기준이야. 지연은 몰라. 버스는 버스 탭에 있어." else "시간표가 없는 구간은 거리로 어림했어. 버스는 버스 탭에 있어.", 12f, looks.faint), 12, 20)
    }

    private fun journeyCard(card: LinearLayout, journey: Journey, place: Int) = with(card) {
        line(text(if (place == 0) "가장 빠른 기차" else "다음 기차", 13f, looks.accent, true))
        line(text(duration(journey.seconds, true), 28f, bold = true), 2)
        val day = if (journey.leave.toLocalDate() == java.time.LocalDate.now()) "" else "내일 "
        val changes = if (journey.legs.size == 1) "직통" else "환승 ${journey.legs.size - 1}번"
        line(text("$day${railClock(journey.leave)} 출발 – ${railClock(journey.arrive)} 도착  ·  $changes", 14f, looks.faint))
        journey.legs.forEach { line(text(railLine(it), 14f), 8) }
    }

    private fun byBus(list: LinearLayout) {
        val goal = to ?: return
        val night = nightHours(setOff().toLocalTime())
        if (night) list.line(text("심야라 지금 다니는 버스만 보여줘.", 14f, looks.faint), 12, 20)
        if (buses.isEmpty()) {
            if (night) return list.line(text("지금 갈 수 있는 심야버스를 못 찾았어.", 15f, looks.faint), 16, 20)
            return list.line(text("버스로 가는 길을 못 찾았어. 서울·경기 밖은 빠진 노선이 많아.", 15f, looks.faint), 16, 20)
        }
        buses.forEachIndexed { i, trip ->
            card(list) {
                setOnClickListener { details(i, buses) }
                val mix = trip.rides.any { !it.bus }
                val kind = if (mix) "버스+지하철" else if (trip.rides.size == 1) "직통" else "다른 길"
                line(text(if (i == 0) "최적" + if (mix) "  ·  버스+지하철" else "" else kind, 13f, looks.accent, true))
                line(text(duration(trip.door, true), 28f, bold = true), 2)
                val changes = if (trip.rides.size == 1) "직통" else "환승 ${trip.rides.size - 1}번"
                line(text("${arrives(trip.hold)} – ${arrives(trip.seconds)}  ·  $changes", 14f, looks.faint))
                line(TripBar(context, looks, trip), 12)
                line(BusLegs(context, looks, trip), 8)
                line(text("도보 ${MapActivity.distance(trip.walkTo + trip.walkFrom)}  ·  자세히 ›", 14f, looks.faint), 10)
            }
        }
        list.line(text("서울·성남은 공식 배차·첫차·막차 기준, 다른 곳 대기는 어림이야. 달리는 시간은 서울에서 잰 시간대별 기록을 써.", 12f, looks.faint), 12, 20)
    }

    private fun withEnds(goal: Spot, trip: Trip): Trip {
        val start = from?.let { it.lat to it.lon } ?: here
        return trip.between(start?.let { Stop("", it.first, it.second) }, Stop("", goal.lat, goal.lon))
    }

    /** The steps of one of [found], by train or bus. Also for the tests. */
    internal fun details(chosen: Int, found: List<Trip> = buses): android.app.Dialog? {
        val goal = to ?: return null
        val trip = found.getOrNull(chosen) ?: return null
        // Guidance follows the phone, so it only makes sense from where they are.
        val walk: (() -> Unit)? = if (from == null && leaving == null) ({ dismiss(); actions.ride(withEnds(goal, trip)) }) else null
        return TripSheet(context, looks, goal.name, found, walk, name(from), chosen, setOff(), leaving != null) { dismiss(); actions.showTrip(goal, withEnds(goal, trip)) }.also { it.show() }
    }

    private fun byRoad(list: LinearLayout, by: By, caveat: String) {
        val goal = to ?: return
        val way = ways[by]
            ?: return list.line(text(if (by == By.Walk) "걸어가기엔 너무 멀어." else "차로 가는 길을 못 찾았어.", 15f, looks.faint), 16, 20)
        card(list) {
            line(text(duration(way.seconds, true), 28f, bold = true))
            line(text("${MapActivity.distance(way.meters)}  ·  ${arrives(way.seconds)} 도착", 15f, looks.faint), 2)
            line(text(caveat, 12f, looks.faint), 8)
            val row = LinearLayout(context)
            row.addView(button("지도에서 보기") { dismiss(); actions.showWay(goal, way, by) }, LinearLayout.LayoutParams(0, -2, 1f))
            if (from == null) {
                row.addView(
                    button("안내 시작", true) { dismiss(); actions.guide(goal, by) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = looks.dp(8) },
                )
            }
            line(row, 14)
        }
    }
}
