package rw.itunda.maps

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

private enum class Mode(val by: By?) { Moto(By.Moto), Car(By.Drive), Bus(null), Walk(By.Walk) }

private fun Mode.words() = when (this) {
    Mode.Moto -> t("Moto", "Moto"); Mode.Car -> t("Car", "Imodoka"); Mode.Bus -> t("Bus", "Bisi"); Mode.Walk -> t("Walk", "Amaguru")
}

private fun Prefer.words() = when (this) {
    Prefer.Fastest -> t("Fastest", "Yihuta"); Prefer.Paved -> t("Paved roads", "Kaburimbo"); Prefer.Shortest -> t("Shortest", "Ngufi")
}

/**
 * Directions as Korean map apps lay them out: From and To across the top, the ways of going under them,
 * and the choice of routes with their steps at the bottom. A null end means where the phone is.
 */
class RouteScreen(
    private val activity: Activity,
    private val looks: MapLooks,
    private val root: FrameLayout,
    private val search: SearchScreen,
    private val here: () -> Pair<Double, Double>?,
    private val draw: (DoubleArray?, Int, Int, List<DoubleArray>) -> Unit,
    private val guide: (Spot, By, Prefer, Spot?) -> Unit,
    private val look: (Double, Double, Int) -> Unit,
    private val closed: () -> Unit,
) {
    private val written = StepList(activity, looks) { lat, lon -> look(lat, lon, bottomHeight() + looks.dp(24)) }
    private val top = panel()
    private val bottom = panel()
    private var from: Spot? = null
    private var to: Spot? = null
    /** A stop on the way, for those who have an errand before they arrive. */
    private var via: Spot? = null
    private var mode = Mode.Moto
    private var prefer = Prefer.Fastest
    private var steps = false
    private var asked = 0
    private var bus = 0
    private var far: Intercity? = null
    /** How many reported cameras stand along each route. */
    private var cameras: Map<Prefer, Int> = emptyMap()

    var shown = false
        private set

    /** For the tests: whether the panel at the bottom reaches into the one at the top. */
    internal val crowded get() = top.visibility == View.VISIBLE && bottom.visibility == View.VISIBLE && bottom.top < top.bottom

    /** For the tests: the routes on offer. */
    internal var ways: Map<Prefer, Way> = emptyMap()
        private set
    internal var trips: List<BusTrip> = emptyList()
        private set

    init {
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(looks.dp(8), looks.dp(8), looks.dp(8), 0) })
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(looks.dp(8), 0, looks.dp(8), looks.dp(8)) })
    }

    internal fun stepsForTest() {
        steps = true
        offer()
    }

    /** For the tests: the corner a touch on the list would show. */
    internal fun turnForTest(index: Int) = ways[prefer]?.turns?.getOrNull(index)?.let { look(it.lat, it.lon, bottomHeight() + looks.dp(24)) }

    private fun bottomHeight() = bottom.height

    internal fun viaForTest(spot: Spot) {
        via = spot
        head()
        find()
    }

    internal fun busForTest() {
        mode = Mode.Bus
        head()
        find()
    }

    private fun panel() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(14), looks.dp(12), looks.dp(14), looks.dp(12))
        background = looks.rounded(looks.card, 22)
        elevation = looks.dp(8).toFloat()
        visibility = View.GONE
        isClickable = true
    }

    private fun text(words: CharSequence, size: Float, color: Int = looks.text) = TextView(activity).apply {
        text = words
        textSize = size
        setTextColor(color)
    }

    private fun chip(words: String, chosen: Boolean, tap: () -> Unit) =
        looks.pill(words, 14f, if (chosen) looks.accent else looks.soft, if (chosen) looks.onAccent else looks.text).apply {
            elevation = 0f
            setPadding(looks.dp(6), looks.dp(9), looks.dp(6), looks.dp(9))
            setOnClickListener { tap() }
        }

    private fun shares(views: List<View>) = LinearLayout(activity).apply {
        views.forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = looks.dp(6) }) }
    }

    private fun below(space: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(space) }

    fun open(start: Spot?, end: Spot?) {
        from = start
        to = end
        via = null
        steps = false
        shown = true
        top.visibility = View.VISIBLE
        head()
        find()
    }

    fun close() {
        asked++
        shown = false
        top.visibility = View.GONE
        bottom.visibility = View.GONE
        closed()
    }

    private fun name(spot: Spot?) = spot?.name ?: t("Your location", "Aho uri")

    private fun head() {
        top.removeAllViews()
        fun end(label: String, spot: Spot?, set: (Spot?) -> Unit) = looks.pill("", 15f, looks.soft).apply {
            text = "$label  ${if (spot == null && label == t("To", "Ujya")) t("Choose a place", "Hitamo ahantu") else name(spot)}"
            gravity = Gravity.START
            elevation = 0f
            setOnClickListener { pick(label, set) }
        }
        val fields = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(end(t("From", "Uva"), from) { from = it })
            via?.takeIf { mode != Mode.Bus }?.let { stop -> addView(end(t("Stop", "Aho unyura"), stop) { via = it }, below(6)) }
            addView(end(t("To", "Ujya"), to) { to = it }, below(6))
        }
        val side = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(chip("✕", false, ::close))
            addView(chip("⇅", false) { from = to.also { to = from }; head(); find() }, below(6))
        }
        top.addView(LinearLayout(activity).apply {
            addView(fields, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(8) })
            addView(side, LinearLayout.LayoutParams(looks.dp(44), -2))
        })
        val ways = Mode.entries.map { m -> chip(m.words(), m == mode) { mode = m; steps = false; head(); find() } }
        // Adds a stop, or takes it away again. Buses go where they go.
        val stop = if (mode == Mode.Bus) null else chip(if (via == null) t("+ Stop", "+ Aho unyura") else t("− Stop", "− Aho unyura"), false) {
            if (via == null) pick(t("Stop", "Aho unyura")) { via = it } else { via = null; head(); find() }
        }
        // A long word is made smaller to stay whole: "Imodoka" must not break in the middle.
        val row = ways + listOfNotNull(stop)
        row.forEach {
            it.maxLines = 1
            it.gravity = Gravity.CENTER
            it.setPadding(looks.dp(2), looks.dp(9), looks.dp(2), looks.dp(9))
            it.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        top.addView(shares(row), below(8))
        // Nothing is closed to someone on foot.
        if (mode != Mode.Walk) {
            val kigali = listOfNotNull(point(from), point(to)).any { Fares.inKigali(it.first, it.second) }
            roadNotice(rwandaNow(), kigali)?.let { top.addView(text(it, 13f, looks.accent), below(8)) }
        }
    }

    /** Choosing one end of the journey. */
    private fun pick(label: String, set: (Spot?) -> Unit) = search.open("$label…", mine = true) { spot ->
        set(spot)
        head()
        find()
    }

    /** Both panels out of the way while a spot is chosen on the map, and back afterwards. */
    fun aside(on: Boolean) {
        if (!shown) return
        val visible = if (on) View.GONE else View.VISIBLE
        top.visibility = visible
        bottom.visibility = visible
    }

    private fun point(spot: Spot?) = spot?.let { it.lat to it.lon } ?: here()

    private fun say(words: String) {
        bottom.removeAllViews()
        bottom.addView(text(words, 15f, looks.faint))
        bottom.visibility = View.VISIBLE
    }

    /** Nowhere to go yet: the likely places are offered under the words asking for one. */
    private fun begin() {
        say(t("Choose where you are going.", "Hitamo aho ujya."))
        bottom.addView(ScrollView(activity).apply {
            addView(starts(activity, looks, name(null), { route ->
                from = route.from
                to = route.to
                mode = Mode.entries.firstOrNull { it.name == route.mode } ?: mode
                head()
                find()
            }, ::find))
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun remember() {
        to?.let { RecentRoutes.add(activity, RecentRoutes.Route(from, it, mode.name)) }
    }

    private fun find() {
        ways = emptyMap()
        trips = emptyList()
        val mine = ++asked
        draw(null, 0, 0, emptyList())
        val end = to ?: return begin()
        val start = point(from) ?: return say(t("Allow location, or choose where you start.", "Emera location, cyangwa uhitemo aho uhera."))
        say(t("Finding the way…", "Ndashaka inzira…"))
        val by = mode.by
        val stop = via
        thread {
            val app = activity.applicationContext
            if (by == null) {
                val result = runCatching { MapStore.bus(app)?.trips(start.first, start.second, end.lat, end.lon) }.getOrNull().orEmpty()
                val long = if (result.isEmpty()) runCatching { intercity(app, start, end) }.getOrNull() else null
                bottom.post { if (mine == asked) { trips = result; far = long; bus = 0; if (result.isNotEmpty() || long != null) remember(); offerBus() } }
            } else {
                val router = runCatching { MapStore.router(app) }.getOrNull()
                // On foot there is nothing to prefer: paved or not, the shortest way is the way.
                val wanted = if (by == By.Walk) listOf(Prefer.Fastest) else Prefer.entries
                val result = wanted.mapNotNull { p ->
                    runCatching { router?.trip(start, stop, end, by, p)?.withLandmarks(app) }.getOrNull()?.let { p to it }
                }.toMap()
                val watched = Cameras.load(app)
                val seen = if (by == By.Walk) emptyMap() else result.mapValues { Cameras.along(watched, it.value.line).size }
                bottom.post { if (mine == asked) { ways = result; cameras = seen; if (result.isNotEmpty()) remember(); offer() } }
            }
        }
    }

    private fun offer() {
        if (ways.isEmpty()) return say(t("No way found on the map.", "Nta nzira ibonetse ku ikarita."))
        if (prefer !in ways) prefer = ways.keys.first()
        val way = ways.getValue(prefer)
        val end = to ?: return
        bottom.removeAllViews()
        // The other routes and the small print give way to the list while it is being read.
        if (ways.size > 1 && !steps) bottom.addView(
            shares(ways.map { (p, one) -> chip("${p.words()}\n${duration(one.seconds)}", p == prefer) { prefer = p; offer() }.apply { gravity = Gravity.CENTER } }),
        )
        if (way.onFoot >= 30 && !steps) bottom.addView(text(t("The last ${distance(way.onFoot)} is on foot, off the road.", "${distance(way.onFoot)} za nyuma ni n'amaguru."), 13f, looks.faint))
        bottom.addView(text("${duration(way.seconds)}  ·  ${distance(way.meters)}  ·  ${clock(way.seconds)}", 18f).apply { paint.isFakeBoldText = true }, below(8))
        val dirt = if (way.unpaved < 100) t("no dirt road marked on the map", "nta muhanda w'igitaka ugaragara") else t("${distance(way.unpaved)} unpaved", "${distance(way.unpaved)} nta kaburimbo")
        if (!steps) bottom.addView(text("$dirt · ${t("estimate, without traffic", "ni ukugereranya")}", 13f, looks.faint))
        val watched = cameras[prefer] ?: 0
        if (watched > 0 && !steps) bottom.addView(
            text(t("Speed cameras reported on the way: $watched", "Kamera zo ku muhanda: $watched"), 14f), below(4),
        )
        if (mode == Mode.Moto && !steps) bottom.addView(
            text(t("Fare about RWF ${Fares.moto(way.meters)}  ·  RURA meter rate of 2022", "Igiciro hafi RWF ${Fares.moto(way.meters)}  ·  RURA 2022"), 14f), below(4),
        )
        // This map knows nothing of today's traffic; Google's can be looked at for the same two ends.
        val start = point(from)
        if (mode != Mode.Walk && !steps && start != null) bottom.addView(
            text(t("Check traffic in Google Maps ↗", "Reba uko imihanda imeze muri Google Maps ↗"), 14f, looks.accent).apply {
                setOnClickListener { openLink(activity, trafficUrl(start, end.lat to end.lon)) }
            }, below(8),
        )
        // Reading the steps needs room, so the ends of the journey step aside for them.
        top.visibility = if (steps) View.GONE else View.VISIBLE
        if (steps) bottom.addView(written.of(way, name(from), end.name), LinearLayout.LayoutParams(-1, root.height * 9 / 20).apply { topMargin = looks.dp(6) })
        val buttons = mutableListOf<View>(chip(if (steps) t("Hide steps", "Hisha intambwe") else t("Steps", "Intambwe"), false) { steps = !steps; offer() })
        // Guidance follows the phone, so it is only offered from where the phone is.
        if (from == null) buttons.add(chip(t("Start", "Tangira"), true) {
            val by = mode.by ?: return@chip
            val stop = via
            close()
            guide(end, by, prefer, stop)
        })
        bottom.addView(shares(buttons), below(10))
        bottom.visibility = View.VISIBLE
        show(way.line, ways.filterKeys { it != prefer }.values.map { it.line })
    }

    private fun offerBus() {
        if (trips.isEmpty()) return far?.let { way ->
            say(between(way))
            bottom.addView(
                chip(t("Other RURA fares", "Ibindi biciro bya RURA"), false) { FareScreen(activity, way.official?.to.orEmpty()).show() }.apply { gravity = Gravity.CENTER },
                below(10),
            )
            show(way.line)
        } ?: say(t("No bus on the map goes this way with one change or less.", "Nta bisi iri ku ikarita ijyayo."))
        bottom.removeAllViews()
        bottom.addView(
            shares(trips.mapIndexed { i, trip ->
                chip("${trip.legs.joinToString(" → ") { it.number }}\n${duration(trip.seconds)}", i == bus) { bus = i; offerBus() }.apply { gravity = Gravity.CENTER }
            }),
        )
        val trip = trips[bus]
        val words = buildList {
            if (trip.walkTo >= 30) add(t("Walk ${distance(trip.walkTo)} to ${trip.legs.first().stops.first().name}", "Genda ${distance(trip.walkTo)} kugera ${trip.legs.first().stops.first().name}"))
            trip.legs.forEach { leg ->
                add(t("Bus ${leg.number}: ${leg.stops.size - 1} stops to ${leg.stops.last().name}", "Bisi ${leg.number}: ibyapa ${leg.stops.size - 1} kugera ${leg.stops.last().name}"))
            }
            if (trip.walkFrom >= 30) add(t("Walk ${distance(trip.walkFrom)} to the end", "Genda ${distance(trip.walkFrom)} usoza"))
        }
        words.forEach { bottom.addView(text(it, 14f), below(6)) }
        trip.legs.filter { it.year.isNotEmpty() }.forEach { leg ->
            bottom.addView(text(t("Bus ${leg.number} is from a ${leg.year} survey and may have changed.", "Bisi ${leg.number}: amakuru yo muri ${leg.year}."), 13f, looks.faint), below(6))
        }
        if (trip.legs.all { leg -> leg.stops.all { Fares.inKigali(it.lat, it.lon) } }) {
            val fare = trip.legs.sumOf { Fares.kigaliBus(it.meters) }
            bottom.addView(text(t("Fare about RWF $fare  ·  RURA April 2026", "Igiciro hafi RWF $fare  ·  RURA 2026"), 14f), below(8))
        }
        bottom.addView(text(t("Rough estimate: there is no bus timetable. Ask for the number at the stop.", "Ni ukugereranya: nta ngengabihe ya bisi."), 12f, looks.faint), below(8))
        bottom.visibility = View.VISIBLE
        val mine = asked
        val chosen = bus
        thread {
            val road = runCatching { MapStore.router(activity.applicationContext) }.getOrNull()
            val line = followed(road, trip.legs.flatMap { it.stops })
            bottom.post { if (mine == asked && chosen == bus) show(line) }
        }
    }

    private fun between(way: Intercity) = listOfNotNull(
        t("Between towns, buses leave from bus parks.", "Hagati y'imijyi, bisi zihagurukira muri gare."),
        way.from?.let { t("Board at ${it.name}", "Fatira bisi kuri ${it.name}") },
        way.to?.let { t("Get off at ${it.name}", "Viramo kuri ${it.name}") },
        way.official?.let { line ->
            val via = if (line.via.isEmpty()) "" else t(" via ${line.via}", " unyuze ${line.via}")
            t("Fare RWF ${line.fare}  ·  ${line.from} → ${line.to}$via  ·  RURA official, April 2026", "Igiciro RWF ${line.fare}  ·  ${line.from} → ${line.to}$via  ·  RURA 2026")
        } ?: t("Fare about RWF ${way.estimate} for ${distance(way.meters)} by road  ·  RURA April 2026 rate", "Igiciro hafi RWF ${way.estimate} (${distance(way.meters)})  ·  RURA 2026"),
        t("There are no bus times here: ask at the park, you may have to change.", "Baza muri gare: ushobora guhindura bisi."),
    ).joinToString("\n\n")

    /** The line, fitted into the map left showing between the two panels. */
    private fun show(line: DoubleArray, others: List<DoubleArray> = emptyList()) {
        bottom.post { if (shown) draw(line, (if (top.visibility == View.VISIBLE) top.bottom else 0) + looks.dp(24), bottom.height + looks.dp(24), others) }
    }
}
