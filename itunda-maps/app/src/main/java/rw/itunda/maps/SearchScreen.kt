package rw.itunda.maps

import android.app.Activity
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

private const val SHORTCUTS = "shortcuts"

private class Line(val spot: Spot, val art: String, val where: String)

/**
 * Searching takes the whole screen, as in Korean map apps: the box at the top, then what was looked for before,
 * and each answer on two lines so that places with the same name can be told apart. The box under the map and
 * both ends of a journey are chosen here.
 */
class SearchScreen(
    private val activity: Activity,
    private val looks: MapLooks,
    root: FrameLayout,
    private val here: () -> Pair<Double, Double>?,
    /** Draws a bus line's way on the map. */
    private val drawn: (DoubleArray?) -> Unit,
    private val onMap: ((Spot?) -> Unit) -> Unit,
) {
    private val page = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(looks.card)
        elevation = looks.dp(12).toFloat()
        visibility = View.GONE
        isClickable = true
    }
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val field = EditText(activity).apply {
        isSingleLine = true
        textSize = 17f
        setTextColor(looks.text)
        setHintTextColor(looks.faint)
        background = null
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setPadding(looks.dp(8), looks.dp(14), looks.dp(8), looks.dp(14))
    }
    private var picked: (Spot?) -> Unit = {}
    /** Added before the page, so that the search page lies over it. */
    internal val banner = LineBanner(activity, looks, root) { drawn(null) }
    private var category: ((Category) -> Unit)? = null
    private var yours = false
    private var first: Spot? = null
    /** The stops of the bus line whose number has just been typed. */
    private var ride: Pair<BusLine, List<BusStop>>? = null
    private var listed: List<Spot> = emptyList()
    private var everything: ((List<Spot>, String) -> Unit)? = null

    val shown get() = page.visibility == View.VISIBLE

    /** For the tests: how many answers are listed. */
    internal var count = 0
        private set

    init {
        val bar = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(sign("←", t("Back", "Subira inyuma"), ::close), LinearLayout.LayoutParams(looks.dp(48), looks.dp(48)))
        bar.addView(field, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(sign("✕", t("Clear", "Siba")) { field.setText("") }, LinearLayout.LayoutParams(looks.dp(48), looks.dp(48)))
        page.addView(bar, LinearLayout.LayoutParams(-1, -2))
        page.addView(rule(), LinearLayout.LayoutParams(-1, looks.dp(1)))
        page.addView(ScrollView(activity).apply { addView(rows) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(page, FrameLayout.LayoutParams(-1, -1))
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = look(s.toString())
        })
        field.setOnEditorActionListener { _, _, _ -> submit(); true }
    }

    /** A name that means one place goes straight to it; anything broader is laid out on the map. */
    private fun submit() {
        ride?.let { return stops(it.first, it.second) }
        val best = first ?: return
        val query = field.text.toString()
        val all = everything
        val one = listed.size == 1 || PlaceSearch.searchedKinds(query) == null && PlaceSearch.means(best, listed, query)
        if (all == null || one) return choose(best)
        close()
        all(listed, query)
    }

    /** For the tests: the keyboard's search key. */
    internal fun enter() = submit()

    /**
     * [chosen] gets the place, or null for "Your location", which is only offered when [mine] is set. The
     * everyday categories are offered when there is a [around] to show them on the map.
     */
    fun open(hint: String, mine: Boolean = false, around: ((Category) -> Unit)? = null, all: ((List<Spot>, String) -> Unit)? = null, chosen: (Spot?) -> Unit) {
        everything = all
        picked = chosen
        category = around
        yours = mine
        field.hint = hint
        page.visibility = View.VISIBLE
        page.bringToFront()
        if (field.text.isEmpty()) usual() else field.setText("")
        field.requestFocus()
        field.post { keyboard(true) }
    }

    fun close() {
        keyboard(false)
        field.clearFocus()
        page.visibility = View.GONE
    }

    /** For the tests. */
    internal fun type(words: String) = field.setText(words)

    private fun keyboard(up: Boolean) {
        val input = activity.getSystemService(InputMethodManager::class.java)
        if (up) input.showSoftInput(field, 0) else input.hideSoftInputFromWindow(field.windowToken, 0)
    }

    private fun choose(spot: Spot?) {
        // A pasted message may say how to find the door as well as where it is.
        if (spot?.kind == "pin") FindIt.received(activity, spot.lat, spot.lon, field.text.toString())
        close()
        picked(spot)
    }

    private fun text(words: CharSequence, size: Float, color: Int = looks.text) = TextView(activity).apply {
        text = words
        textSize = size
        setTextColor(color)
    }

    private fun sign(mark: String, says: String, tap: () -> Unit) = text(mark, 20f).apply {
        gravity = Gravity.CENTER
        contentDescription = says
        setOnClickListener { tap() }
    }

    private fun rule() = View(activity).apply { setBackgroundColor(looks.soft) }

    /** A flat row with a picture, a name and a quieter line under it. */
    private fun row(art: String, name: String, under: String, tap: () -> Unit) {
        val row = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = looks.dp(56)
            setPadding(looks.dp(16), looks.dp(10), looks.dp(16), looks.dp(10))
            setOnClickListener { tap() }
        }
        row.addView(text(Art.lead(activity, art, "", 20), 16f, looks.faint), LinearLayout.LayoutParams(looks.dp(32), -2))
        val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(name, 16f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        if (under.isNotEmpty()) words.addView(text(under, 13f, looks.faint).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        rows.addView(row)
        rows.addView(rule(), LinearLayout.LayoutParams(-1, looks.dp(1)).apply { marginStart = looks.dp(48) })
    }

    private fun far(spot: Spot) = here()?.let { distance(PlaceSearch.meters(it.first, it.second, spot.lat, spot.lon)) }

    private fun art(kind: String) = CATEGORIES.firstOrNull { kind in it.kinds }?.art ?: "line-pin"

    /** Before anything is typed. */
    private fun usual() {
        browsing++
        rows.removeAllViews()
        count = 0
        first = null
        ride = null
        listed = emptyList()
        category?.let(::categories)
        shortcuts()
        if (yours) row("line-compass", t("Your location", "Aho uri"), "") { choose(null) }
        row("line-pin", t("Choose on the map", "Hitamo ku ikarita"), t("Slide the map to the exact spot", "Imura ikarita ugere aho ushaka")) {
            val then = picked
            close()
            onMap(then)
        }
        row("line-pin", t("Find by district and village", "Shakisha ku karere n'umudugudu"), t("Province › district › sector › cell › village", "Intara › akarere › umurenge › akagari › umudugudu")) { browse(emptyList()) }
        row("line-pin", t("Bus fares between towns", "Ibiciro bya bisi hagati y'imijyi"), t("Official RURA fares, all lines", "Ibiciro bya RURA byose")) {
            keyboard(false)
            FareScreen(activity).show()
        }
        val saved = SavedPlaces.all(activity).filter { it.tag == SavedPlaces.STAR }.take(6)
        saved.forEach { (tag, spot) ->
            row(SavedPlaces.art(tag), spot.name, far(spot).orEmpty()) { choose(spot) }
        }
        val kept = SavedPlaces.all(activity)
        val recent = SavedPlaces.recent(activity).filter { past -> kept.none { it.spot.name == past.name } }
        recent.forEach { spot -> row("clock", spot.name, listOfNotNull(kindName(spot.kind).ifEmpty { null }, far(spot)).joinToString(" · ")) { choose(spot) } }
        if (recent.isNotEmpty()) rows.addView(text(t("Clear recent places", "Siba aho waherutse kureba"), 14f, looks.faint).apply {
            gravity = Gravity.CENTER
            minHeight = looks.dp(48)
            setOnClickListener { SavedPlaces.forget(activity); usual() }
        })
        if (rows.childCount == 0 || (saved.isEmpty() && recent.isEmpty())) rows.addView(help(t(
            "Type a place, a street such as KN 78 Street, a village with its cell or a plot number, or paste a location someone sent you.",
            "Andika ahantu, umuhanda, umudugudu n'akagari, nimero y'ikibanza, cyangwa aho umuntu yakoherereje.",
        )))
    }

    /** Which step of choosing by area is being waited for; anything newer on the screen makes it stale. */
    private var browsing = 0

    private fun browse(path: List<String>) {
        keyboard(false)
        val turn = ++browsing
        val app = activity.applicationContext
        thread {
            val names = AddressBrowse.under(app, path)
            rows.post {
                if (turn != browsing || !shown) return@post
                rows.removeAllViews()
                row("line-pin", t("↑ Back", "↑ Subira inyuma"), path.joinToString(" › ")) { if (path.isEmpty()) usual() else browse(path.dropLast(1)) }
                rows.addView(help(AddressBrowse.step(path.size)))
                names.forEach { name ->
                    row("line-pin", name, "") {
                        if (path.size < 4) return@row browse(path + name)
                        thread {
                            val village = AddressBrowse.village(app, path, name)
                            rows.post { if (turn == browsing && shown && village != null) choose(village) }
                        }
                    }
                }
            }
        }
    }

    /** One direction of a bus number, stop by stop. A stop opens on the map, and so can the whole way. */
    private fun stops(line: BusLine, calls: List<BusStop>) {
        keyboard(false)
        browsing++
        rows.removeAllViews()
        fun spot(stop: BusStop) = Spot(stop.name, "", "bus_stop", stop.lat, stop.lon)
        row("line-pin", t("↑ Back", "↑ Subira inyuma"), t("Bus ${line.number} → ${calls.last().name}", "Bisi ${line.number} → ${calls.last().name}")) { look(field.text.toString()) }
        row("line-compass", t("Show the whole line on the map", "Erekana inzira yose ku ikarita"), "") {
            val app = activity.applicationContext
            thread {
                val way = followed(runCatching { MapStore.router(app) }.getOrNull(), calls)
                rows.post {
                    if (!shown) return@post
                    close()
                    along(line, calls, way)
                }
            }
        }
        if (line.year.isNotEmpty()) rows.addView(help(t("From a ${line.year} survey: the line may have changed.", "Amakuru yo muri ${line.year}: inzira ishobora kuba yarahindutse.")))
        calls.forEachIndexed { i, stop -> row("line-pin", "${i + 1}. ${stop.name}", far(spot(stop)).orEmpty()) { choose(spot(stop)) } }
    }

    /** The way drawn on the open map and named; a tap on the name lists its stops. */
    private fun along(line: BusLine, calls: List<BusStop>, way: DoubleArray) {
        drawn(way)
        banner.show(t("Bus ${line.number} → ${calls.last().name}", "Bisi ${line.number} → ${calls.last().name}"), way) {
            page.visibility = View.VISIBLE
            page.bringToFront()
            stops(line, calls)
        }
    }

    /** The rest of a ride from a stop's card. [open] shows the stop that is then chosen from the list. */
    fun ride(leg: Leg, way: DoubleArray, open: (Spot) -> Unit) {
        picked = { spot -> spot?.let(open) }
        everything = null
        category = null
        field.setText("")
        along(BusLine(leg.number, emptyList(), leg.year), leg.stops, way)
    }

    /** Home and work, one tap each; until they are set, the tap sets them under the pin. */
    private fun shortcuts() {
        val line = LinearLayout(activity).apply { setPadding(looks.dp(14), looks.dp(10), looks.dp(14), looks.dp(4)) }
        val kept = SavedPlaces.all(activity)
        listOf(
            Triple(SavedPlaces.HOME, t("Home", "Mu rugo"), t("Set home", "Shyiraho mu rugo")),
            Triple(SavedPlaces.WORK, t("Work", "Ku kazi"), t("Set work", "Shyiraho ku kazi")),
        ).forEach { (tag, name, set) ->
            val spot = kept.firstOrNull { it.tag == tag }?.spot
            val chip = looks.pill("", 15f, looks.soft, if (spot == null) looks.faint else looks.text).apply {
                text = Art.lead(activity, SavedPlaces.art(tag), if (spot == null) set else listOfNotNull(name, far(spot)).joinToString("\n"), 18)
                elevation = 0f
                minHeight = looks.dp(48)
                gravity = Gravity.CENTER
                setOnClickListener {
                    if (spot != null) return@setOnClickListener choose(spot)
                    val then = picked
                    close()
                    onMap { at ->
                        if (at != null) SavedPlaces.toggle(activity, tag, at)
                        then(at)
                    }
                }
            }
            line.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(8) })
        }
        line.tag = SHORTCUTS
        rows.addView(line)
    }

    /** For the tests: the Home (0) or Work (1) button. */
    internal fun tapShortcut(at: Int) = rows.findViewWithTag<LinearLayout>(SHORTCUTS).getChildAt(at).performClick()

    private fun help(words: String) = text(words, 14f, looks.faint).apply { setPadding(looks.dp(16), looks.dp(20), looks.dp(16), looks.dp(20)) }

    private fun categories(show: (Category) -> Unit) {
        val line = LinearLayout(activity).apply { setPadding(looks.dp(14), looks.dp(10), looks.dp(14), looks.dp(10)) }
        CATEGORIES.forEach { one ->
            val chip = looks.pill("", fill = looks.soft).apply {
                text = Art.lead(activity, one.art, t(one.english, one.rw), 17)
                elevation = 0f
                setOnClickListener { close(); show(one) }
            }
            line.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
        }
        rows.addView(HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false; addView(line) })
        rows.addView(rule(), LinearLayout.LayoutParams(-1, looks.dp(1)))
    }

    private fun look(query: String) {
        if (!shown) return
        if (query.isBlank()) return usual()
        browsing++
        val near = here()
        val app = activity.applicationContext
        thread {
            val found = runCatching { PlaceSearch.find(app, query, near) }.getOrDefault(emptyList()).take(20).map { spot ->
                // Many places share a name: say which sector and district each is in.
                val where = spot.street.takeIf { spot.kind == "umudugudu" || spot.kind == "pin" || spot.kind == "plot" }
                    ?: listOfNotNull(spot.street.ifEmpty { null }, Areas.at(app, spot.lat, spot.lon)?.first?.let { "${it.sector}, ${it.district}" })
                        .joinToString(", ")
                Line(spot, art(spot.kind), where)
            }
            // A bus number opens its line, from the map's own search only: a line is not a place to set out for.
            val bus = if (category == null) null else runCatching { MapStore.bus(app) }.getOrNull()
            val rides = bus?.numbered(query).orEmpty().map { line -> line to line.stops.map { bus!!.stops[it] } }
            rows.post {
                if (query != field.text.toString()) return@post
                rows.removeAllViews()
                ride = rides.firstOrNull()
                rides.forEach { (line, calls) ->
                    row("line-compass", t("Bus ${line.number} → ${calls.last().name}", "Bisi ${line.number} → ${calls.last().name}"),
                        t("${calls.size} stops from ${calls.first().name}", "Ibyapa ${calls.size} uhereye ${calls.first().name}")) { stops(line, calls) }
                }
                count = found.size
                first = found.firstOrNull()?.spot
                listed = found.map { it.spot }
                if (everything != null && found.size > 1) {
                    row("line-pin", t("Show all ${found.size} on the map", "Erekana byose ${found.size} ku ikarita"), "") { val all = everything; close(); all?.invoke(listed, query) }
                }
                val around = PlaceSearch.searchedAround(query)
                found.forEach { line ->
                    // "Near an area" is listed by how close to that area, so that is the distance to show.
                    val measured = around?.let { distance(PlaceSearch.meters(it.lat, it.lon, line.spot.lat, line.spot.lon)) + t(" from ${it.name}", " uvuye ${it.name}") }
                    val under = listOfNotNull(kindName(line.spot.kind).ifEmpty { null }, measured ?: far(line.spot), line.where.ifEmpty { null })
                    row(line.art, line.spot.name, under.joinToString(" · ")) { choose(line.spot) }
                }
                if (found.isEmpty() && rides.isEmpty()) rows.addView(help(
                    if (Parcels.upi(query) != null) t("Plot not found. Looking one up needs internet.", "Ikibanza nticyabonetse. Bisaba interineti.")
                    else t("Nothing found. Try a village with its cell, or go back and hold the map.", "Nta kintu kibonetse. Gerageza umudugudu n'akagari, cyangwa ufate ku ikarita."),
                ))
            }
        }
    }
}
