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

    private fun text(words: String, size: Float, color: Int) = TextView(context).apply {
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
        pickTrain = null
        openTrip = null
        view.removeAllViews()
        view.visibility = View.VISIBLE
        val head = LinearLayout(context).apply { gravity = Gravity.TOP }
        head.addView(text(place.name, 21f, looks.text).apply { paint.isFakeBoldText = true }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(looks.pill("✕", fill = looks.soft).apply { elevation = 0f; setOnClickListener { hide(); closed() } })
        view.addView(head)
        val far = from?.let { MapActivity.distance(PlaceSearch.meters(it.first, it.second, place.lat, place.lon)) }
        view.addView(text(listOfNotNull(kindName(place.kind).ifEmpty { null }, far, place.english.ifEmpty { null }).joinToString(" · "), 14f, looks.faint))
        view.addView(saveRow(place), LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        val waiting = when {
            from != null -> "가는 길 찾는 중…"
            allowed -> "현재 위치 찾는 중…"
            else -> "위치를 허용하면 가는 길을 알려줄게."
        }
        val note = text(waiting, 14f, looks.faint).apply { setPadding(0, looks.dp(10), 0, 0) }
        view.addView(note)
        if (from == null) return
        thread {
            val ways = runCatching {
                val router = Directions.router(context)
                By.entries.mapNotNull { by -> router?.route(from.first, from.second, place.lat, place.lon, by)?.let { by to it } }
            }.getOrDefault(emptyList())
            // By train only when that beats walking all the way.
            val trips = runCatching { Transit.subway(context)?.choices(from.first, from.second, place.lat, place.lon) }.getOrNull().orEmpty()
                .filter { trip -> ways.none { it.first == By.Walk && it.second.seconds <= trip.seconds } }
            view.post { if (spot == place) offer(place, ways, trips, note) }
        }
    }

    private fun saveRow(place: Spot): LinearLayout {
        val row = LinearLayout(context)
        fun fill() {
            row.removeAllViews()
            val on = SavedPlaces.tags(context, place)
            listOf(SavedPlaces.STAR to "저장", SavedPlaces.HOME to "집", SavedPlaces.WORK to "회사").forEach { (tag, words) ->
                val chosen = tag in on
                val icon = when (tag) { SavedPlaces.HOME -> "🏠"; SavedPlaces.WORK -> "🏢"; else -> if (chosen) "★" else "☆" }
                val chip = looks.pill("$icon $words", 13f, if (chosen) looks.accent else looks.soft, if (chosen) looks.onAccent else looks.text)
                chip.elevation = 0f
                chip.setOnClickListener { SavedPlaces.toggle(context, tag, place); fill() }
                row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
            }
        }
        fill()
        return row
    }

    /** For the tests. */
    internal var pickTrain: (() -> Unit)? = null
    internal var openTrip: (() -> android.app.Dialog)? = null

    private fun offer(place: Spot, ways: List<Pair<By, Way>>, trips: List<Trip>, note: TextView) {
        val trip = trips.firstOrNull()
        pickTrain = null
        openTrip = null
        if (ways.isEmpty() && trip == null) {
            note.text = "가는 길을 못 찾았어."
            return
        }
        note.text = "교통 상황·열차 시간표·버스 제외"
        note.textSize = 12f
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
            val chip = chip((if (by == By.Walk) "🚶 " else "🚗 ") + duration(way.seconds, true) + "\n" + MapActivity.distance(way.meters))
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
            val chip = chip("🚇 " + duration(trip.seconds, true) + "\n" + if (trip.rides.size == 1) "직통" else "환승 ${trip.rides.size - 1}번")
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
                val more = looks.pill("경로 자세히 보기 ›", 15f, looks.soft).apply { elevation = 0f; setOnClickListener { details() } }
                steps.addView(more, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
                steps.visibility = View.VISIBLE
                rides(trip.rides)
                start.text = "${trip.rides.first().stops.first().name}역까지 걷기 안내"
                start.setOnClickListener { walkToStation() }
            }
            chip.setOnClickListener { pick() }
            pickTrain = pick
            openTrip = details
            pick
        }
        view.addView(choices, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        view.addView(steps, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        view.addView(start, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(12) })
        // Walking when it is a short stroll, otherwise the car.
        val walk = shown.indexOfFirst { it.first == By.Walk && it.second.seconds <= 20 * 60 }
        // A short stroll is walked; further off, the train is what most people take.
        if (walk >= 0) picks[walk]() else train?.invoke() ?: picks.last()()
    }
}
