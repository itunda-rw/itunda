package rw.itunda.jason

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RectF
import android.location.LocationManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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

private val SHORTCUTS = listOf(
    Triple("coffee", "카페", setOf("cafe")),
    Triple("restaurant", "음식점", setOf("restaurant", "fast_food")),
    Triple("market", "편의점", setOf("convenience")),
    Triple("transit", "지하철역", setOf("station")),
    Triple("face-mask", "약국", setOf("pharmacy", "chemist")),
    Triple("face-thermometer", "병원", setOf("hospital", "clinic", "doctors")),
    Triple("bank", "ATM", setOf("atm", "bank")),
)

/** Jason's own map: search, places nearby, a card for each place and guidance to it. All of it on the phone. */
@Suppress("DEPRECATION") // MapLibre's simple markers and lines are enough here.
class MapActivity : Activity() {
    private lateinit var view: MapView
    private var map: MapLibreMap? = null
    private lateinit var looks: MapLooks
    private lateinit var search: EditText
    private lateinit var results: LinearLayout
    private lateinit var header: LinearLayout
    private lateinit var side: LinearLayout
    private lateinit var sheet: PlaceSheet
    internal lateinit var nearby: NearbyPanel
        private set
    private lateinit var navigator: Navigator
    @Volatile private var asked = ""
    private val scope = MainScope()
    /** What is on the map, kept so that it can be drawn again when the colours change. */
    private var marked: List<Spot> = emptyList()
    private var line: DoubleArray? = null
    /** Set once the map has drawn, for the tests. */
    @Volatile var ready = false
        private set

    private val prefs get() = getSharedPreferences("map", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        looks = MapLooks(this, prefs.getBoolean("dark", true))
        view = MapView(this)
        view.onCreate(savedInstanceState)
        build()
        view.getMapAsync { loaded ->
            map = loaded
            loaded.uiSettings.isAttributionEnabled = false
            loaded.uiSettings.isLogoEnabled = false
            // A flat map: lighter to draw and easier to read.
            loaded.uiSettings.isTiltGesturesEnabled = false
            loaded.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) nearby.moved() }
            loaded.uiSettings.setCompassMargins(0, looks.dp(130), looks.dp(14), 0)
            val here = here()
            loaded.cameraPosition = CameraPosition.Builder()
                .target(here?.let { LatLng(it.first, it.second) } ?: LatLng(37.5665, 126.9780))
                .zoom(if (here == null) 11.0 else 15.5).build()
            loaded.addOnMapClickListener { tapped(it) }
            loaded.addOnMapLongClickListener { select(Spot("선택한 위치", "", "", it.latitude, it.longitude)); true }
            loaded.setOnMarkerClickListener { marker ->
                marked.firstOrNull { it.lat == marker.position.latitude && it.lon == marker.position.longitude }?.let(::open)
                true
            }
            if (MapStore.ready(this)) drawMap { show(intent) }
        }
    }

    /** Puts the screen together: the map with everything floating over it. */
    private fun build() {
        val dp = looks::dp
        search = EditText(this).apply {
            hint = "장소, 가게, 역 검색"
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
        val chips = LinearLayout(this).apply { setPadding(dp(2), dp(8), dp(2), dp(6)) }
        val route = looks.pill("", fill = looks.accent, ink = looks.onAccent).apply { text = Art.lead(context, "line-compass", "길찾기"); setOnClickListener { sheet.directions(null, here()) } }
        chips.addView(route, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        SHORTCUTS.forEach { (art, words, kinds) ->
            chips.addView(looks.pill("").apply { text = Art.lead(context, art, words, 19); setOnClickListener { around(kinds) } }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            addView(search, LinearLayout.LayoutParams(-1, -2))
            addView(HorizontalScrollView(this@MapActivity).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(chips) })
            addView(results, LinearLayout.LayoutParams(-1, -2))
        }
        side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(looks.pill(if (looks.dark) "☀" else "☾", 20f).apply { setOnClickListener { switchColours() } }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(looks.pill("◎", 22f).apply { setOnClickListener { toMe() } }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(10) })
        }
        val credit = TextView(this).apply {
            text = "© OpenStreetMap contributors"
            textSize = 10f
            setTextColor(looks.faint)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        val root = FrameLayout(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(if (looks.dark) 0xFF1A1924.toInt() else 0xFFF4F2ED.toInt())
            addView(view)
            addView(credit, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            addView(side, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(12), dp(28)) })
            addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(10), dp(12), 0) })
        }
        sheet = PlaceSheet(this, looks, { header.visibility = View.VISIBLE; draw(it) }, { spot, by -> guide(spot, by) }, ::drawTrains) { clearMap() }
        root.addView(sheet.view, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(8), 0, dp(8), dp(8)) })
        nearby = NearbyPanel(this, looks, root, side, { map }, ::here, { found -> marked = found; line = null; redraw() }, ::select)
        navigator = Navigator(this, root, looks, { map }, ::draw) { header.visibility = View.VISIBLE; side.visibility = View.VISIBLE }
        setContentView(root)
        if (!MapStore.ready(this)) offerDownload(root)
    }

    private fun drawMap(then: () -> Unit = {}) {
        val style = runCatching { style() }.getOrNull()
        if (style == null) {
            search.hint = "지도를 못 열었어 · The map couldn't open"
            return
        }
        map?.setStyle(Style.Builder().fromJson(style)) {
            PoiIcons.add(this, it, looks.dark)
            ready = true
            showMe(it)
            then()
        }
    }

    /** The drawing rules, pointed at the downloaded files. */
    private fun style(): String = assets.open(if (looks.dark) "map-dark.json" else "map-light.json").bufferedReader().use { it.readText() }
        .replace("asset://map/korea.pmtiles", "file://${MapStore.tiles(this).absolutePath}")
        .replace("asset://map/subway.geojson", "file://${MapStore.subway(this).absolutePath}")

    /** One button until the map is on the phone, showing how far the download has got. */
    private fun offerDownload(root: FrameLayout) {
        val again = MapStore.hasOld(this)
        val button = looks.pill("", 17f, looks.accent, looks.onAccent).apply { setPadding(looks.dp(24), looks.dp(16), looks.dp(24), looks.dp(16)) }
        root.addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val tick = object : Runnable {
            override fun run() {
                if (isDestroyed) return
                when (val state = MapStore.state(this@MapActivity)) {
                    MapStore.State.Missing -> button.text = if (again) "새 지도 받기 · Update the map" else "전국 지도 받기 · Download Korea"
                    MapStore.State.Failed -> button.text = "다시 받기 · Try again"
                    is MapStore.State.Running -> button.text = if (state.waiting) "인터넷 기다리는 중 · Waiting for internet"
                    else "받는 중 ${state.done / 1_000_000} / ${state.total / 1_000_000} MB"
                    MapStore.State.Ready -> {
                        root.removeView(button)
                        drawMap { show(intent) }
                        return
                    }
                }
                button.postDelayed(this, 1_000)
            }
        }
        button.setOnClickListener {
            if (MapStore.state(this) is MapStore.State.Running) return@setOnClickListener
            if (!MapStore.download(this)) button.text = "저장 공간이 2 GB 필요해 · Free 2 GB first"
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
        move(here.first, here.second, 16.0)
    }

    private fun switchColours() {
        prefs.edit().putBoolean("dark", !looks.dark).commit()
        recreate()
    }

    /** What is actually drawn right now, for the tests. */
    internal fun drawn(): String {
        val loaded = map ?: return "no map"
        val all = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        val counts = listOf("building", "side", "third", "main", "poi-dot", "station-dot").joinToString { "$it=${loaded.queryRenderedFeatures(all, it).size}" }
        return "zoom ${"%.2f".format(loaded.cameraPosition.zoom)} $counts"
    }

    internal fun move(lat: Double, lon: Double, zoom: Double) {
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom), 300)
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

    /** Before anything is typed: home, work, starred places and the last few looked at. */
    internal fun remembered() {
        results.removeAllViews()
        val saved = SavedPlaces.all(this)
        saved.take(6).forEach { (tag, spot) ->
            row(Art.lead(this, SavedPlaces.art(tag), (if (tag == SavedPlaces.STAR) "" else "$tag  ·  ") + spot.name), spot)
        }
        SavedPlaces.recent(this).filter { recent -> saved.none { it.spot.name == recent.name } }.take(8 - saved.take(6).size)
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
        val hit = loaded.queryRenderedFeatures(box, "station-dot", "station-name", "poi-dot")
            .firstOrNull { it.hasProperty("name") }
        if (hit == null) {
            nearby.hide()
            sheet.hide()
            header.visibility = View.VISIBLE
            return false
        }
        val kind = if (hit.hasProperty("kind")) hit.getStringProperty("kind") else "station"
        val where = hit.geometry() as? org.maplibre.geojson.Point
        select(Spot(hit.getStringProperty("name"), "", kind, where?.latitude() ?: at.latitude, where?.longitude() ?: at.longitude))
        return true
    }

    /** One place: a pin on it, the camera over it and its card. */
    internal fun select(spot: Spot) {
        header.visibility = View.VISIBLE
        SavedPlaces.looked(this, spot)
        marked = listOf(spot)
        line = null
        open(spot)
        move(spot.lat, spot.lon, 16.0)
    }

    private fun open(spot: Spot) {
        asked = ""
        nearby.hide()
        results.removeAllViews()
        hideKeyboard()
        redraw()
        val here = here()
        sheet.show(spot, here, allowed())
        // Allowed but not yet found: ask for a fresh fix, and fill the card in when it comes.
        if (here == null && allowed()) {
            scope.launch { Directions.here(applicationContext)?.let { if (sheet.holds(spot)) sheet.show(spot, it.latitude to it.longitude, true) } }
        }
    }

    /** Every place of a kind around the middle of the screen. */
    internal fun around(kinds: Set<String>) {
        hideKeyboard()
        results.removeAllViews()
        sheet.hide()
        nearby.search(kinds)
    }

    private fun clearMap() {
        header.visibility = View.VISIBLE
        nearby.hide()
        marked = emptyList()
        line = null
        trains = emptyList()
        redraw()
    }

    private fun redraw() {
        val loaded = map ?: return
        loaded.clear()
        line?.let { at ->
            val points = (0 until at.size / 2).map { LatLng(at[it * 2], at[it * 2 + 1]) }
            loaded.addPolyline(PolylineOptions().addAll(points).color(looks.onAccent).width(10f))
            loaded.addPolyline(PolylineOptions().addAll(points).color(looks.accent).width(7f))
        }
        trains.forEach { ride ->
            val points = ride.stops.map { LatLng(it.lat, it.lon) }
            loaded.addPolyline(PolylineOptions().addAll(points).color(looks.onAccent).width(10f))
            loaded.addPolyline(PolylineOptions().addAll(points).color(Color.parseColor(ride.colour)).width(7f))
        }
        val pin = IconFactory.getInstance(this).fromBitmap(looks.pin())
        marked.forEach { loaded.addMarker(MarkerOptions().position(LatLng(it.lat, it.lon)).title(it.name).icon(pin)) }
    }

    /** A journey by subway: each train in its line's colour. */
    private fun drawTrains(rides: List<Ride>) {
        // A ride across town needs the room: the search box steps aside until the card closes.
        nearby.hide()
        header.visibility = View.GONE
        trains = rides
        line = null
        redraw()
        val all = rides.flatMap { ride -> ride.stops.map { LatLng(it.lat, it.lon) } }
        if (all.size < 2) return
        // After the card has its new height, so that the whole ride shows in what is left above it.
        sheet.view.post {
            val below = (sheet.view.height + looks.dp(24)).coerceAtMost(view.height * 4 / 5)
            map?.animateCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(all).build(), looks.dp(40), looks.dp(48), looks.dp(40), below))
        }
    }

    private var trains: List<Ride> = emptyList()

    /** The way there, with all of it in view above the card. */
    private fun draw(points: DoubleArray) {
        nearby.hide()
        trains = emptyList()
        line = points
        redraw()
        if (points.size < 4) return
        val all = (0 until points.size / 2).map { LatLng(points[it * 2], points[it * 2 + 1]) }
        map?.animateCamera(
            CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(all).build(), looks.dp(48), looks.dp(130), looks.dp(48), looks.dp(260)),
            300,
        )
    }

    /** For the tests: start guidance, and say where the phone is. */
    internal fun tryGuide(spot: Spot, by: By) {
        navigator.pretending = true
        guide(spot, by)
    }

    internal fun stopGuide() = navigator.stop()

    internal val card get() = sheet

    internal fun pretend(lat: Double, lon: Double, meters: Float = 5f) =
        navigator.at(android.location.Location("test").apply { latitude = lat; longitude = lon; accuracy = meters })

    internal val guidance get() = navigator.words

    private fun guide(spot: Spot, by: By) {
        nearby.hide()
        sheet.hide()
        header.visibility = View.GONE
        side.visibility = View.GONE
        navigator.start(spot, by)
    }

    private fun show(intent: Intent) {
        val name = intent.getStringExtra(NAME) ?: return
        val spot = Spot(name, "", "", intent.getDoubleExtra(LAT, 0.0), intent.getDoubleExtra(LON, 0.0))
        val names = intent.getStringArrayExtra(MORE_NAMES)
        val at = intent.getDoubleArrayExtra(MORE_AT)
        select(spot)
        if (names != null && at != null) {
            marked = marked + names.mapIndexed { i, other -> Spot(other, "", "", at[i * 2], at[i * 2 + 1]) }
            redraw()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (ready) show(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            navigator.stop() -> Unit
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
    override fun onDestroy() { scope.cancel(); navigator.close(); view.onDestroy(); super.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); view.onSaveInstanceState(outState) }

    companion object {
        private const val NAME = "name"
        private const val LAT = "lat"
        private const val LON = "lon"
        private const val MORE_NAMES = "moreNames"
        private const val MORE_AT = "moreAt"

        /** Opens the map, at [spot] with [others] marked too. Its card works out the way there. */
        fun open(context: Context, spot: Spot? = null, others: List<Spot> = emptyList()) {
            val intent = Intent(context, MapActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            spot?.let { intent.putExtra(NAME, it.name).putExtra(LAT, it.lat).putExtra(LON, it.lon) }
            if (others.isNotEmpty()) {
                intent.putExtra(MORE_NAMES, others.map { it.name }.toTypedArray())
                intent.putExtra(MORE_AT, others.flatMap { listOf(it.lat, it.lon) }.toDoubleArray())
            }
            context.startActivity(intent)
        }

        fun distance(meters: Double): String = if (meters < 1000) "${meters.toInt()} m" else "%.1f km".format(meters / 1000)
    }
}
