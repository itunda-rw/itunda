package rw.itunda.maps

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.RectF
import android.location.LocationManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

private val KIGALI = LatLng(-1.9441, 30.0619)

/** Whether a position is in or right next to Rwanda, where the map has something to show. */
fun onTheMap(lat: Double, lon: Double) = lat in -2.9..-1.0 && lon in 28.8..31.0

/** itunda Maps: search, places nearby, a card for each place and guidance to it. All of it on the phone. */
@Suppress("DEPRECATION") // MapLibre's simple markers and lines are enough here.
class MapActivity : Activity() {
    private lateinit var view: MapView
    private var map: MapLibreMap? = null
    private lateinit var looks: MapLooks
    private lateinit var search: EditText
    private lateinit var results: LinearLayout
    private lateinit var header: LinearLayout
    private lateinit var side: LinearLayout
    internal lateinit var routes: RouteScreen
        private set
    internal lateinit var sheet: PlaceSheet
    internal lateinit var nearby: NearbyPanel
        private set
    internal lateinit var navigator: Navigator
    @Volatile private var asked = ""
    private var marked: List<Spot> = emptyList()
    private var line: DoubleArray? = null

    /** Set once the map has drawn, for the tests. */
    @Volatile var ready = false
        private set

    private val prefs get() = getSharedPreferences("map", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.load(this)
        MapLibre.getInstance(this)
        looks = MapLooks(this, prefs.getBoolean("dark", false))
        view = MapView(this)
        view.onCreate(savedInstanceState)
        build()
        view.getMapAsync { loaded ->
            map = loaded
            loaded.uiSettings.isAttributionEnabled = false
            loaded.uiSettings.isLogoEnabled = false
            // A flat map with north up: lighter to draw and easier to read.
            loaded.uiSettings.isTiltGesturesEnabled = false
            loaded.uiSettings.isCompassEnabled = false
            loaded.uiSettings.isRotateGesturesEnabled = false
            val here = here()?.takeIf { onTheMap(it.first, it.second) }
            loaded.cameraPosition = CameraPosition.Builder()
                .target(here?.let { LatLng(it.first, it.second) } ?: KIGALI)
                .zoom(if (here == null) 12.5 else 15.5).build()
            loaded.addOnMapClickListener { tapped(it) }
            loaded.addOnMapLongClickListener { pinned(it.latitude, it.longitude); true }
            loaded.setOnMarkerClickListener { marker ->
                marked.firstOrNull { it.lat == marker.position.latitude && it.lon == marker.position.longitude }?.let(::open)
                true
            }
            if (MapStore.ready(this)) drawMap()
        }
    }

    /** Puts the screen together: the map with everything floating over it. */
    private fun build() {
        val dp = looks::dp
        search = EditText(this).apply {
            hint = t("Search places in Rwanda", "Shakisha ahantu mu Rwanda")
            isSingleLine = true
            textSize = 17f
            setTextColor(looks.text)
            setHintTextColor(looks.faint)
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = looks.rounded(looks.card)
            elevation = dp(5).toFloat()
            setOnFocusChangeListener { _, focused -> if (focused && text.isBlank()) remembered() }
            setOnClickListener { if (text.isBlank()) remembered() }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = look(s.toString())
            })
        }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            addView(search, LinearLayout.LayoutParams(-1, -2))
            addView(HorizontalScrollView(this@MapActivity).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(chips()) })
            addView(results, LinearLayout.LayoutParams(-1, -2))
        }
        side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(looks.pill("◎", 22f).apply { setOnClickListener { toMe() } }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        val credit = TextView(this).apply {
            text = "© OpenStreetMap contributors"
            textSize = 10f
            setTextColor(looks.faint)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(ground())
            addView(view)
            addView(credit, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            addView(side, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(12), dp(28)) })
            addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(10), dp(12), 0) })
        }
        sheet = PlaceSheet(this, looks, ::directions, ::draw) { clearMap() }
        root.addView(sheet.view, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(8), 0, dp(8), dp(8)) })
        nearby = NearbyPanel(this, looks, root, { map }, ::here, { found -> marked = found; line = null; redraw() }, ::select)
        routes = RouteScreen(this, looks, root, ::here, ::drawRoute, ::guide) { clearMap() }
        navigator = Navigator(this, root, looks, { map }, { draw(it) }) {
            header.visibility = android.view.View.VISIBLE
            side.visibility = android.view.View.VISIBLE
            clearMap()
        }
        setContentView(root)
        keepClearOfBars(window, root, ground(), !looks.dark)
        if (!MapStore.ready(this)) offerDownload(root)
    }

    /** Categories, then the language and the colours. */
    private fun chips() = LinearLayout(this).apply {
        setPadding(looks.dp(2), looks.dp(8), looks.dp(2), looks.dp(6))
        fun chip(words: CharSequence, tap: () -> Unit) = looks.pill("").apply {
            text = words
            elevation = looks.dp(2).toFloat()
            setOnClickListener { tap() }
            addView(this, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
        }
        chip(Art.lead(this@MapActivity, "line-compass", t("Directions", "Inzira"))) { directions(null, null) }
        CATEGORIES.forEach { category -> chip(Art.lead(this@MapActivity, category.art, t(category.english, category.rw), 17)) { around(category) } }
        chip(if (Lang.rw) "English" else "Kinyarwanda") { Lang.swap(this@MapActivity); recreate() }
        chip(if (looks.dark) t("Light map", "Ikarita yera") else t("Dark map", "Ikarita yijimye")) {
            prefs.edit().putBoolean("dark", !looks.dark).commit()
            recreate()
        }
    }

    private fun ground() = if (looks.dark) 0xFF1A1924.toInt() else 0xFFF4F2ED.toInt()

    private fun drawMap() {
        val style = runCatching {
            assets.open(if (looks.dark) "map-dark.json" else "map-light.json").bufferedReader().use { it.readText() }
                .replace("asset://map/rwanda.pmtiles", "file://${MapStore.tiles(this).absolutePath}")
        }.getOrNull() ?: return
        map?.setStyle(Style.Builder().fromJson(style)) {
            PoiIcons.add(this, it, looks.dark)
            ready = true
            showMe(it)
        }
    }

    /** One button until the map is on the phone, showing how far the download has got. */
    private fun offerDownload(root: FrameLayout) {
        val button = looks.pill("", 17f, looks.accent, looks.onAccent).apply { setPadding(looks.dp(24), looks.dp(16), looks.dp(24), looks.dp(16)) }
        root.addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val tick = object : Runnable {
            override fun run() {
                if (isDestroyed) return
                when (val state = MapStore.state(this@MapActivity)) {
                    MapStore.State.Missing -> button.text = t("Download the map of Rwanda", "Kura ikarita y'u Rwanda")
                    MapStore.State.Failed -> button.text = t("Try again", "Ongera ugerageze")
                    is MapStore.State.Running -> button.text = if (state.waiting) t("Waiting for internet", "Ndategereza interineti")
                    else t("Downloading", "Biramanuka") + " ${state.done / 1_000_000} / ${state.total / 1_000_000} MB"
                    MapStore.State.Ready -> {
                        root.removeView(button)
                        drawMap()
                        return
                    }
                }
                button.postDelayed(this, 1_000)
            }
        }
        button.setOnClickListener {
            if (MapStore.state(this) is MapStore.State.Running) return@setOnClickListener
            if (!MapStore.download(this)) button.text = t("Free 600 MB first", "Banza usibe MB 600")
        }
        tick.run()
    }

    private fun allowed() = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** A position for the tests, which run on a phone that has none. */
    internal var standingAt: Pair<Double, Double>? = null

    private fun here(): Pair<Double, Double>? {
        standingAt?.let { return it }
        if (!allowed()) return null
        val manager = getSystemService(LocationManager::class.java)
        return manager.getProviders(true).mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let { it.latitude to it.longitude }
    }

    private fun showMe(style: Style) {
        if (!allowed()) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return
        }
        runCatching {
            map?.locationComponent?.run {
                activateLocationComponent(LocationComponentActivationOptions.builder(this@MapActivity, style).build())
                isLocationComponentEnabled = true
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        map?.style?.let { if (allowed()) showMe(it) }
    }

    private fun toMe() {
        val here = here() ?: return map?.style?.let(::showMe) ?: Unit
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(here.first, here.second), 16.0), 300)
    }

    internal fun move(lat: Double, lon: Double, zoom: Double) {
        map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom))
    }

    private fun hideKeyboard() {
        search.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
    }

    private fun row(words: CharSequence, spot: Spot) = looks.pill("", 16f).apply {
        text = words
        gravity = Gravity.START
        setPadding(looks.dp(18), looks.dp(13), looks.dp(18), looks.dp(13))
        setOnClickListener { search.clearFocus(); search.setText(""); select(spot) }
        results.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(4) })
    }

    /** Before anything is typed: home, work, saved places and the last few looked at. */
    private fun remembered() {
        results.removeAllViews()
        val saved = SavedPlaces.all(this).take(6)
        saved.forEach { (tag, spot) ->
            val label = when (tag) { SavedPlaces.HOME -> t("Home", "Mu rugo") + "  ·  "; SavedPlaces.WORK -> t("Work", "Ku kazi") + "  ·  "; else -> "" }
            row(Art.lead(this, SavedPlaces.art(tag), label + spot.name), spot)
        }
        SavedPlaces.recent(this).filter { recent -> saved.none { it.spot.name == recent.name } }.take(8 - saved.size)
            .forEach { row(Art.lead(this, "clock", it.name), it) }
    }

    private fun look(query: String) {
        asked = query
        if (query.isBlank()) return if (search.hasFocus()) remembered() else results.removeAllViews()
        val from = here()
        thread {
            val found = runCatching { PlaceSearch.find(applicationContext, query, from) }.getOrDefault(emptyList())
            runOnUiThread {
                if (query != asked) return@runOnUiThread
                results.removeAllViews()
                found.take(6).forEach { spot ->
                    val more = listOfNotNull(kindName(spot.kind).ifEmpty { null }, from?.let { distance(PlaceSearch.meters(it.first, it.second, spot.lat, spot.lon)) })
                    row((listOf(spot.name) + more).joinToString("  ·  "), spot)
                }
            }
        }
    }

    /** A tap on something drawn on the map opens its card; a tap on bare map closes it. */
    private fun tapped(at: LatLng): Boolean {
        val loaded = map ?: return false
        hideKeyboard()
        results.removeAllViews()
        val point = loaded.projection.toScreenLocation(at)
        val reach = looks.dp(14).toFloat()
        val box = RectF(point.x - reach, point.y - reach, point.x + reach, point.y + reach)
        if (routes.shown) return false
        val hit = loaded.queryRenderedFeatures(box, "bus-dot", "bus-name", "poi-dot", "place-name").firstOrNull { it.hasProperty("name") }
        if (hit == null) {
            nearby.hide()
            sheet.hide()
            clearMap()
            return false
        }
        val kind = if (hit.hasProperty("kind")) hit.getStringProperty("kind") else ""
        val where = hit.geometry() as? org.maplibre.geojson.Point
        val name = hit.getStringProperty("name")
        val lat = where?.latitude() ?: at.latitude
        val lon = where?.longitude() ?: at.longitude
        // The search database knows the phone number and hours that the drawing does not.
        thread {
            val known = runCatching { PlaceSearch.nearest(applicationContext, lat, lon).firstOrNull { it.name == name } }.getOrNull()
            runOnUiThread { select(known ?: Spot(name, "", kind, lat, lon)) }
        }
        return true
    }

    /** Any point, held: the card for it, named after what is closest. */
    internal fun pinned(lat: Double, lon: Double) {
        thread {
            val near = runCatching {
                PlaceSearch.nearest(applicationContext, lat, lon).minByOrNull { PlaceSearch.meters(lat, lon, it.lat, it.lon) }
            }.getOrNull()
            val name = near?.let { t("Near ${it.name}", "Hafi ya ${it.name}") } ?: t("Dropped pin", "Aho wahisemo")
            runOnUiThread { select(Spot(name, "", "pin", lat, lon)) }
        }
    }

    /** One place: a pin on it, the camera over it and its card. */
    internal fun select(spot: Spot) {
        SavedPlaces.looked(this, spot)
        marked = listOf(spot)
        line = null
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(spot.lat, spot.lon), 16.0), 300)
        open(spot)
    }

    private fun open(spot: Spot) {
        asked = ""
        nearby.hide()
        results.removeAllViews()
        hideKeyboard()
        redraw()
        sheet.show(spot, here())
    }

    /** The directions screen takes over from the search box and the card. */
    internal fun directions(from: Spot?, to: Spot?) {
        hideKeyboard()
        results.removeAllViews()
        search.setText("")
        sheet.hide()
        nearby.hide()
        header.visibility = android.view.View.GONE
        side.visibility = android.view.View.GONE
        routes.open(from, to)
    }

    internal fun around(category: Category) {
        hideKeyboard()
        results.removeAllViews()
        sheet.hide()
        nearby.search(category)
    }

    private fun clearMap() {
        header.visibility = android.view.View.VISIBLE
        side.visibility = android.view.View.VISIBLE
        nearby.hide()
        marked = emptyList()
        line = null
        redraw()
    }

    private fun redraw() {
        val loaded = map ?: return
        loaded.clear()
        line?.let { at ->
            val points = (0 until at.size / 2).map { LatLng(at[it * 2], at[it * 2 + 1]) }
            loaded.addPolyline(PolylineOptions().addAll(points).color(0xFF3B35A8.toInt()).width(10f))
            loaded.addPolyline(PolylineOptions().addAll(points).color(looks.accent).width(7f))
        }
        // Many places get small dots, one place a pin.
        val pin = IconFactory.getInstance(this).fromBitmap(if (marked.size > 1) looks.dot() else looks.pin())
        marked.forEach { loaded.addMarker(MarkerOptions().position(LatLng(it.lat, it.lon)).title(it.name).icon(pin)) }
    }

    /** A bus number's way, drawn from the card of a stop. */
    private fun draw(points: DoubleArray?) {
        nearby.hide()
        line = points
        redraw()
        if (points != null && sheet.shown) sheet.view.post { fit(points, looks.dp(130), (sheet.view.height + looks.dp(24)).coerceAtMost(view.height * 3 / 5)) }
    }

    /** A way on the directions screen, fitted between its two panels. */
    private fun drawRoute(points: DoubleArray?, above: Int, below: Int) {
        line = points
        marked = emptyList()
        redraw()
        if (points != null) fit(points, above, below)
    }

    private fun fit(points: DoubleArray, above: Int, below: Int) {
        if (points.size < 4) return
        val all = (0 until points.size / 2).map { LatLng(points[it * 2], points[it * 2 + 1]) }
        // Panels that leave no map between them would be refused, so some is always kept.
        val room = view.height - looks.dp(120)
        val under = below.coerceAtMost(room - above.coerceAtMost(room / 2))
        map?.animateCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(all).build(), looks.dp(48), above.coerceAtMost(room / 2), looks.dp(48), under), 300)
    }

    internal fun guide(spot: Spot, by: By, prefer: Prefer = Prefer.Fastest) {
        nearby.hide()
        sheet.hide()
        header.visibility = android.view.View.GONE
        side.visibility = android.view.View.GONE
        navigator.start(spot, by, prefer)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            navigator.stop() -> Unit
            routes.shown -> routes.close()
            sheet.shown -> { sheet.hide(); clearMap() }
            nearby.shown -> clearMap()
            results.childCount > 0 -> search.setText("").also { results.removeAllViews() }
            else -> super.onBackPressed()
        }
    }

    override fun onStart() { super.onStart(); view.onStart() }
    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { view.onPause(); super.onPause() }
    override fun onStop() { view.onStop(); super.onStop() }
    override fun onDestroy() { navigator.close(); view.onDestroy(); super.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); view.onSaveInstanceState(outState) }
}
