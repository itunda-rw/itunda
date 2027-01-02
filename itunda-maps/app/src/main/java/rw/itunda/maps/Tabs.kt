package rw.itunda.maps

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Everything "Nearby" can look for, the everyday ones first. */
private val MORE = listOf(
    Category("line-home", "Hotel", "Hoteli", setOf("hotel", "guest_house", "motel", "hostel")),
    Category("coffee", "Café", "Kafe", setOf("cafe")),
    Category("line-school", "School", "Ishuri", setOf("school", "university", "college")),
    Category("line-plus", "Police", "Polisi", setOf("police")),
    Category("line-star", "Worship", "Insengero", setOf("place_of_worship")),
    Category("line-star", "Sights", "Ahasurwa", setOf("attraction", "museum", "viewpoint")),
    Category("briefcase", "Government", "Leta", setOf("government", "townhall", "diplomatic")),
    Category("line-bank", "ATM", "ATM", setOf("atm")),
)

/**
 * The bar along the bottom, as Korean map apps have it: Nearby, Directions, Saved and the map's own
 * settings. Each opens a sheet above the bar, one at a time.
 */
class Tabs(
    private val context: Context,
    private val looks: MapLooks,
    root: FrameLayout,
    private val around: (Category) -> Unit,
    private val directions: () -> Unit,
    private val picked: (Spot) -> Unit,
    private val changed: () -> Unit,
) {
    private val sheet = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(14), looks.dp(12), looks.dp(14), looks.dp(12))
        background = looks.rounded(looks.card, 22)
        elevation = looks.dp(7).toFloat()
        visibility = View.GONE
        isClickable = true
    }
    private var open = ""
    val bar = LinearLayout(context).apply {
        setBackgroundColor(looks.card)
        elevation = looks.dp(6).toFloat()
        isClickable = true
    }

    val shown get() = sheet.visibility == View.VISIBLE

    /** For the tests: the open sheet. */
    internal val panel: LinearLayout get() = sheet

    init {
        tab("line-compass", t("Nearby", "Hafi")) { toggle("nearby", ::nearby) }
        tab("line-pin", t("Directions", "Inzira")) { close(); directions() }
        tab("line-star", t("Saved", "Byabitswe")) { toggle("saved", ::saved) }
        tab("line-plus", t("Map", "Ikarita")) { toggle("map", ::settings) }
        root.addView(bar, FrameLayout.LayoutParams(-1, looks.dp(BAR), Gravity.BOTTOM))
        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(looks.dp(8), 0, looks.dp(8), looks.dp(BAR + 8)) })
    }

    private fun tab(art: String, words: String, tap: () -> Unit) {
        val item = TextView(context).apply {
            text = android.text.TextUtils.concat(Art.lead(context, art, "", 22), "\n", words)
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(looks.text)
            setOnClickListener { tap() }
        }
        bar.addView(item, LinearLayout.LayoutParams(0, -1, 1f))
    }

    fun close() {
        open = ""
        sheet.visibility = View.GONE
    }

    private fun toggle(which: String, fill: () -> Unit) {
        if (open == which) return close()
        open = which
        sheet.removeAllViews()
        fill()
        sheet.visibility = View.VISIBLE
    }

    private fun words(value: CharSequence, size: Float = 15f, color: Int = looks.text) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun line(value: CharSequence, tap: () -> Unit) = words(value).apply {
        setPadding(looks.dp(6), looks.dp(12), looks.dp(6), looks.dp(12))
        setOnClickListener { tap() }
        sheet.addView(this)
    }

    private fun nearby() {
        (CATEGORIES + MORE).chunked(4).forEach { four ->
            val row = LinearLayout(context)
            four.forEach { category ->
                val cell = words(android.text.TextUtils.concat(Art.lead(context, category.art, "", 26), "\n", t(category.english, category.rw)), 12f)
                cell.gravity = Gravity.CENTER
                cell.setPadding(0, looks.dp(10), 0, looks.dp(10))
                cell.setOnClickListener { close(); around(category) }
                row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            sheet.addView(row)
        }
        sheet.addView(emergencyNumbers(context, looks))
    }

    private fun saved() {
        val kept = SavedPlaces.all(context)
        val recent = SavedPlaces.recent(context).filter { r -> kept.none { it.spot.name == r.name } }
        if (kept.isEmpty() && recent.isEmpty()) {
            sheet.addView(words(t("Places you save or open will be listed here.", "Ahantu ubitse cyangwa ufunguye hazagaragara hano."), 14f, looks.faint))
            return
        }
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun row(value: CharSequence, spot: Spot) = rows.addView(
            words(value).apply {
                setPadding(looks.dp(6), looks.dp(11), looks.dp(6), looks.dp(11))
                setOnClickListener { close(); picked(spot) }
            },
        )
        kept.forEach { (tag, spot) ->
            val label = when (tag) { SavedPlaces.HOME -> t("Home", "Mu rugo") + "  ·  "; SavedPlaces.WORK -> t("Work", "Ku kazi") + "  ·  "; else -> "" }
            row(Art.lead(context, SavedPlaces.art(tag), label + spot.name), spot)
        }
        recent.forEach { row(Art.lead(context, "clock", it.name), it) }
        sheet.addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, looks.dp(260)))
    }

    private fun settings() {
        val prefs = context.getSharedPreferences("map", Context.MODE_PRIVATE)
        fun swap(key: String, now: Boolean) {
            prefs.edit().putBoolean(key, !now).commit()
            changed()
        }
        val hills = prefs.getBoolean("hills", true)
        line(if (hills) t("Hide hills", "Hisha imisozi") else t("Show hills", "Erekana imisozi")) { swap("hills", hills) }
        line(if (looks.dark) t("Light map", "Ikarita yera") else t("Dark map", "Ikarita yijimye")) { swap("dark", looks.dark) }
        satellite()
        val numbers = NumberLabels.on(context)
        line(if (numbers) t("Hide house numbers", "Hisha nimero z'inzu") else t("Show house numbers", "Erekana nimero z'inzu")) {
            NumberLabels.show(context, !numbers)
            changed()
        }
        val plots = PlotLines.on(context)
        line(if (plots) t("Hide plot lines", "Hisha imbibi z'ibibanza") else t("Show plot lines (uses internet)", "Erekana imbibi z'ibibanza (interineti)")) {
            PlotLines.show(context, !plots)
            changed()
        }
        line(if (Lang.rw) "English" else "Kinyarwanda") { Lang.swap(context); changed() }
        line(t("Check added places (reviewers)", "Gusuzuma ahantu (abagenzuzi)")) { close(); ReviewScreen(context, picked).open() }
        sheet.addView(words("© OpenStreetMap contributors (ODbL). Buildings also Google and Microsoft, through Overture (ODbL). Places: Overture Maps Foundation (CDLA Permissive 2.0), " +
                "including Foursquare Labs (Apache 2.0). Villages: 2022 census, NISR. Markets, tourism sites, district offices, and Kigali street and building names: National Land Authority, geodata.rw. Areas: World Bank (CC BY 4.0). Plot lines and UPIs: National Land Authority, geodata.rw. " +
                "Some health facilities, schools, places of worship, sports grounds, sites and bus parks: Rwanda Ministry of Infrastructure geoportal. Some Kigali bus routes: Digital Transport for Africa, 2019 survey. " +
                "Satellite: ESA WorldCover 2021, modified Copernicus Sentinel data (CC BY 4.0). Photos: Wikimedia Commons, each credited on its card. Land cover: ESA WorldCover (CC BY 4.0). Speed cameras: MapAtlas / MapMetrics driver reports, 2024 (CC BY 4.0), mapatlas.eu/camera-index. Terrain: SRTM, GMTED2010 courtesy of the U.S. Geological Survey.", 11f, looks.faint))
    }

    /** Turns the satellite picture on and off, fetching it the first time. */
    private fun satellite() {
        if (Satellite.here(context)) {
            val on = Satellite.on(context)
            line(if (on) t("Drawn map", "Ikarita ishushanyije") else t("Satellite view", "Ifoto ya satelite")) {
                Satellite.show(context, !on)
                changed()
            }
            return
        }
        val row = line("") {}
        val tick = object : Runnable {
            override fun run() {
                if (!row.isAttachedToWindow) return
                val done = Satellite.progress(context)
                if (Satellite.here(context)) return changed()
                row.text = if (done == null) t("Satellite view (rough) · $SATELLITE_MB MB", "Ifoto ya satelite (ntisobanutse) · MB $SATELLITE_MB")
                else t("Downloading satellite", "Satelite iramanuka") + " $done / $SATELLITE_MB MB"
                if (done != null) row.postDelayed(this, 1_000)
            }
        }
        row.setOnClickListener {
            if (Satellite.progress(context) == null) Satellite.download(context)
            tick.run()
        }
        row.text = t("Satellite view (rough) · $SATELLITE_MB MB", "Ifoto ya satelite (ntisobanutse) · MB $SATELLITE_MB")
        row.post(tick)
    }

    companion object {
        const val BAR = 58
        private const val SATELLITE_MB = 16
    }
}
