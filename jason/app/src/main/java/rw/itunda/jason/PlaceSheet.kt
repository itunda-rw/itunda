package rw.itunda.jason

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

/** The card for one place: what it is, how long each way takes, and a button to be guided there. */
class PlaceSheet(
    private val context: Context,
    private val looks: MapLooks,
    private val draw: (DoubleArray) -> Unit,
    private val guide: (Spot, By) -> Unit,
    private val rides: (List<Ride>) -> Unit,
    private val follow: (Trip) -> Unit,
    private val closed: () -> Unit,
) {
    val view = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(20), looks.dp(16), looks.dp(20), looks.dp(16))
        background = looks.rounded(looks.card, 24)
        elevation = looks.dp(8).toFloat()
        visibility = View.GONE
        isClickable = true
    }
    private var spot: Spot? = null
    /** Moves the map to a stop of the route being looked at. */
    var look: (Stop) -> Unit = {}
    private var shownFrom: Pair<Double, Double>? = null
    private var shownAllowed = false

    private fun text(words: CharSequence, size: Float, color: Int) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
    }

    fun hide() {
        spot = null
        view.visibility = View.GONE
    }

    val shown get() = view.visibility == View.VISIBLE

    fun holds(place: Spot) = spot == place

    fun show(place: Spot, from: Pair<Double, Double>?, allowed: Boolean) {
        spot = place
        shownFrom = from
        shownAllowed = allowed
        pickTrain = null
        openTrip = null
        view.removeAllViews()
        view.visibility = View.VISIBLE
        val head = LinearLayout(context).apply { gravity = Gravity.TOP }
        head.addView(text(place.name, 21f, looks.text).apply { paint.isFakeBoldText = true }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(looks.pill("✕", fill = looks.soft).apply { elevation = 0f; setOnClickListener { hide(); closed() } })
        view.addView(head)
        val far = from?.let { MapActivity.distance(PlaceSearch.meters(it.first, it.second, place.lat, place.lon)) }
        view.addView(text(listOfNotNull(kindName(place.kind).ifEmpty { null }, far).joinToString(" · "), 14f, looks.faint))
        view.addView(saveRow(place), LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        if (place.kind == "bus_stop" || place.kind == "station") {
            view.addView(liveSection(context, looks, place), LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(8) })
        }
        if (place.kind == "station") view.addView(nextTrains(context, looks, place.name))
        if (place.kind == "bus_stop") buses(place)
        val waiting = when {
            from != null -> Art.lead(context, "face-think", "가는 길 찾는 중…", 22)
            allowed -> Art.lead(context, "face-think", "현재 위치 찾는 중…", 22)
            else -> "위치를 허용하면 가는 길을 알려줄게."
        }
        val note = text(waiting, 14f, looks.faint).apply { setPadding(0, looks.dp(10), 0, 0) }
        view.addView(note)
        // Until a way is found, the two ends can still be chosen.
        val ends = LinearLayout(context)
        endButtons(ends, place, from)
        view.addView(ends, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        if (from == null) return
        thread {
            val ways = runCatching {
                val router = Directions.router(context)
                By.entries.mapNotNull { by -> router?.route(from.first, from.second, place.lat, place.lon, by)?.let { by to it } }
            }.getOrDefault(emptyList())
            // By train only when that beats walking all the way.
            val trips = runCatching { Transit.subway(context)?.ways(context, from.first, from.second, place.lat, place.lon) }.getOrNull().orEmpty()
                .filter { trip -> ways.none { it.first == By.Walk && it.second.seconds <= trip.door } }
            view.post { if (spot == place) offer(place, ways, trips, note, ends, from) }
        }
    }

    /** 출발 and 도착, as Korean map apps have them: a way from this place, or to it. */
    private fun endButtons(row: LinearLayout, place: Spot, here: Pair<Double, Double>?) {
        fun add(words: String, tap: () -> Unit) {
            val pill = looks.pill(words, 16f, looks.soft).apply {
                elevation = 0f
                setPadding(looks.dp(16), looks.dp(13), looks.dp(16), looks.dp(13))
                setOnClickListener { tap() }
            }
            row.addView(pill, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(6) })
        }
        add("출발") { directions(null, here, place) }
        add("도착") { directions(place, here) }
    }

    /** The numbers that call at this stop; tapping one draws where it goes from here. */
    private fun buses(place: Spot) {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        box.addView(text("버스 찾는 중…", 13f, looks.faint))
        view.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        thread {
            val bus = BusData.bus(context)
            val calling = bus?.board(place.lat, place.lon, java.time.LocalDateTime.now()).orEmpty()
            view.post {
                if (spot != place) return@post
                box.removeAllViews()
                val note = when {
                    bus == null -> "버스 자료를 못 받았어. 인터넷을 확인해줘."
                    calling.isEmpty() -> "이 정류장의 노선은 아직 지도 자료에 없어."
                    else -> "첫차·막차는 출발지 기준이야. 누르면 노선이 보여."
                }
                openRoute = calling.firstOrNull { it.running }?.let { first -> { route(place, first) } }
                box.addView(busRows(context, looks, calling) { route(place, it) })
                box.addView(text(note, 12f, looks.faint).apply { setPadding(0, looks.dp(6), 0, 0) })
            }
        }
    }

    /** For the tests: opens the first running route of the stop on the card. */
    internal var openRoute: (() -> Unit)? = null

    /** One bus from this stop, as Korean map apps show a route: drawn on the map, with every stop ahead. */
    private fun route(place: Spot, called: Calling) {
        view.removeAllViews()
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(looks.pill("‹", 20f, looks.soft).apply { elevation = 0f; setOnClickListener { show(place, shownFrom, shownAllowed); rides(emptyList()) } })
        val name = text("${called.ride.said}  ${called.ride.stops.last().name} 방면", 17f, looks.text).apply { paint.isFakeBoldText = true }
        head.addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = looks.dp(10); marginEnd = looks.dp(8) })
        head.addView(looks.pill("✕", fill = looks.soft).apply { elevation = 0f; setOnClickListener { hide(); closed() } })
        view.addView(head)
        view.addView(text("${place.name}에서 타고 가는 시간 · 지금 시간대 기준 어림", 12f, looks.faint).apply { setPadding(0, looks.dp(6), 0, looks.dp(4)) })
        view.addView(routeStops(context, looks, called) { look(it) })
        rides(listOf(called.ride))
    }

    private fun saveRow(place: Spot): LinearLayout {
        val row = LinearLayout(context)
        fun fill() {
            row.removeAllViews()
            val on = SavedPlaces.tags(context, place)
            listOf(SavedPlaces.STAR to "저장", SavedPlaces.HOME to "집", SavedPlaces.WORK to "회사").forEach { (tag, words) ->
                val chosen = tag in on
                val art = SavedPlaces.art(tag)
                val chip = looks.pill("", 13f, if (chosen) looks.soft else looks.card, if (chosen) looks.accent else looks.faint)
                chip.text = Art.lead(context, art, words, 16)
                chip.elevation = 0f
                chip.setOnClickListener { SavedPlaces.toggle(context, tag, place); fill() }
                row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
            }
        }
        fill()
        return row
    }

    /** The 길찾기 screen, towards [to] when a place is already chosen. */
    fun directions(to: Spot?, here: Pair<Double, Double>?, start: Spot? = null): RouteScreen {
        val actions = RouteActions(
            showWay = { goal, way, by ->
                draw(way.line)
                val art = if (by == By.Walk) "line-mwalk" else "line-mcar"
                summary(goal, Art.lead(context, art, duration(way.seconds, true) + " · " + MapActivity.distance(way.meters)), here)
            },
            showTrip = { goal, trip ->
                summary(goal, Art.lead(context, "transit", duration(trip.door, true) + " · " + trip.rides.joinToString(" → ") { it.line }), here)
                rides(trip.rides)
            },
            guide = { goal, by -> hide(); guide(goal, by) },
            ride = { trip -> hide(); follow(trip) },
        )
        return RouteScreen(context, looks, here, to, actions, start).also { it.show() }
    }

    /** A small card under a way drawn on the map: what it is, back to 길찾기, or close. */
    private fun summary(goal: Spot, words: CharSequence, here: Pair<Double, Double>?) {
        spot = goal
        pickTrain = null
        openTrip = null
        view.removeAllViews()
        view.visibility = View.VISIBLE
        val head = LinearLayout(context).apply { gravity = Gravity.TOP }
        head.addView(text(goal.name, 19f, looks.text).apply { paint.isFakeBoldText = true }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(looks.pill("✕", fill = looks.soft).apply { elevation = 0f; setOnClickListener { hide(); closed() } })
        view.addView(head)
        view.addView(text(words, 15f, looks.faint))
        val back = looks.pill("길찾기로 돌아가기", 15f, looks.soft).apply { elevation = 0f; setOnClickListener { directions(goal, here) } }
        view.addView(back, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
    }

    /** For the tests. */
    internal var pickTrain: (() -> Unit)? = null
    internal var openTrip: (() -> android.app.Dialog)? = null

    /** For the tests: a trip timed from a moment they choose. */
    internal fun tripAt(trips: List<Trip>, now: java.time.LocalDateTime): android.app.Dialog =
        TripSheet(context, looks, "서울역", trips, null, opened = now).also { it.show() }

    private fun offer(place: Spot, ways: List<Pair<By, Way>>, trips: List<Trip>, note: TextView, ends: View, from: Pair<Double, Double>) {
        val trip = trips.firstOrNull()
        pickTrain = null
        openTrip = null
        if (ways.isEmpty() && trip == null) {
            note.text = Art.lead(context, "face-sad", "가는 길을 못 찾았어.", 22)
            return
        }
        // The caveats are on the trip's own page; here they would only be noise.
        note.visibility = View.GONE
        ends.visibility = View.GONE
        val choices = LinearLayout(context)
        val steps = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val start = looks.pill("안내 시작", 17f, looks.accent, looks.onAccent).apply { setPadding(0, looks.dp(13), 0, looks.dp(13)) }
        val chips = ArrayList<TextView>()
        fun chosen(chip: TextView) = chips.forEach {
            it.background = looks.rounded(if (it === chip) looks.accent else looks.soft)
            it.setTextColor(if (it === chip) looks.onAccent else looks.text)
        }
        fun chip(words: String) = looks.pill(words, 13.5f, looks.soft).apply {
            elevation = 0f
            setPadding(looks.dp(4), looks.dp(9), looks.dp(4), looks.dp(9))
            chips.add(this)
            choices.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(6) })
        }
        // Nobody wants an hours-long walk offered beside a train or a car.
        val shown = ways.filter { it.first != By.Walk || it.second.seconds <= 60 * 60 }.ifEmpty { if (trip == null) ways else emptyList() }
        val picks = shown.map { (by, way) ->
            val art = if (by == By.Walk) "line-mwalk" else "line-mcar"
            val chip = chip("")
            chip.text = Art.lead(context, art, duration(way.seconds, true), 17)
            val pick = {
                chosen(chip)
                steps.visibility = View.GONE
                draw(way.line)
                start.text = "안내 시작"
                start.setOnClickListener { hide(); guide(place, by) }
            }
            chip.setOnClickListener { pick() }
            pick
        }
        val train = trip?.let {
            val chip = chip("")
            chip.text = Art.lead(context, "transit", duration(trip.door, true), 17)
            // Walking to the first station is the part that needs directions.
            val walkToStation = {
                val first = trip.rides.first().stops.first()
                val exit = trip.exitIn
                hide()
                guide(Spot("${first.name}역", "", "station", exit?.lat ?: first.lat, exit?.lon ?: first.lon), By.Walk)
            }
            val details = {
                TripSheet(context, looks, place.name, trips, walkToStation).also { it.show() }
            }
            val pick = {
                chosen(chip)
                steps.removeAllViews()
                steps.addView(TripBar(context, looks, trip))
                val changes = if (trip.rides.size == 1) "직통" else "환승 ${trip.rides.size - 1}번"
                val more = text("$changes  ·  자세히 ›", 14f, looks.faint).apply { gravity = Gravity.END; setPadding(0, looks.dp(8), 0, 0) }
                steps.addView(more, LinearLayout.LayoutParams(-1, -2))
                steps.setOnClickListener { details() }
                steps.visibility = View.VISIBLE
                rides(trip.rides)
                start.text = "${trip.rides.first().stops.first().name}역 걷기 안내"
                start.setOnClickListener { walkToStation() }
            }
            chip.setOnClickListener { pick() }
            pickTrain = pick
            openTrip = details
            pick
        }
        view.addView(choices, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        view.addView(steps, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        val bottom = LinearLayout(context)
        endButtons(bottom, place, from)
        bottom.addView(start, LinearLayout.LayoutParams(0, -2, 1f))
        view.addView(bottom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(12) })
        // Walking when it is a short stroll, otherwise the car.
        val walk = shown.indexOfFirst { it.first == By.Walk && it.second.seconds <= 20 * 60 }
        // A short stroll is walked; further off, the train is what most people take.
        if (walk >= 0) picks[walk]() else train?.invoke() ?: picks.last()()
    }
}
