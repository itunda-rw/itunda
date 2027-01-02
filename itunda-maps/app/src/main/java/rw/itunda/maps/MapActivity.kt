package rw.itunda.maps

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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
    internal lateinit var view: MapView
    internal var map: MapLibreMap? = null
    private lateinit var looks: MapLooks
    private lateinit var search: EditText
    internal lateinit var chooser: Chooser
        private set
    internal lateinit var find: SearchScreen
        private set
    private lateinit var header: LinearLayout
    private lateinit var side: LinearLayout
    internal lateinit var tabs: Tabs
        private set
    internal lateinit var routes: RouteScreen
        private set
    internal lateinit var sheet: PlaceSheet
    internal lateinit var nearby: NearbyPanel
        private set
    internal lateinit var navigator: Navigator
    private var marked: List<Spot> = emptyList()
    private var line: DoubleArray? = null
    /** The other ways on offer, drawn faintly under the chosen one. */
    private var others: List<DoubleArray> = emptyList()
    /** The edge of the area being looked at. */
    internal var border: Outline = emptyList()
        private set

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
            loaded.uiSettings.isTiltGesturesEnabled = false
            loaded.uiSettings.isCompassEnabled = false
            tools.watch(loaded, view)
            val here = here()?.takeIf { onTheMap(it.first, it.second) }
            loaded.cameraPosition = CameraPosition.Builder()
                .target(here?.let { LatLng(it.first, it.second) } ?: KIGALI)
                .zoom(if (here == null) 12.5 else 15.5).build()
            loaded.addOnMapClickListener { tapped(it) }
            loaded.addOnMapLongClickListener { pinned(it.latitude, it.longitude); true }
            loaded.setOnMarkerClickListener { marker ->
                if (!routes.shown) marked.firstOrNull { it.lat == marker.position.latitude && it.lon == marker.position.longitude }?.let { nearby.keep(); open(it) }
                true
            }
            if (MapStore.ready(this)) drawMap()
            open(intent)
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
        }
        search.isFocusable = false
        search.setOnClickListener {
            find.open(search.hint.toString(), around = ::around, all = ::listed) { spot -> spot?.let(::select) }
        }
        header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            addView(search, LinearLayout.LayoutParams(-1, -2))
            addView(HorizontalScrollView(this@MapActivity).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(chips()) })
        }
        side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fun round(sign: String, tap: () -> Unit) =
                addView(looks.pill(sign, 22f).apply { setOnClickListener { tap() } }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(8) })
            round("+") { map?.animateCamera(CameraUpdateFactory.zoomIn()) }
            round("−") { map?.animateCamera(CameraUpdateFactory.zoomOut()) }
            round("◎", ::toMe)
            gravity = Gravity.END
            mine = SendMine(looks, ::pinned)
            addView(mine.view, 0)
        }
        val credit = TextView(this).apply {
            text = "© OpenStreetMap, Overture Maps"
            textSize = 10f
            setTextColor(looks.faint)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(ground())
            addView(view)
            addView(credit, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { bottomMargin = dp(Tabs.BAR) })
            addView(side, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(12), dp(Tabs.BAR + 16)) })
            addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(10), dp(12), 0) })
        }
        tools = MapTools(looks, root, side)
        // Added first, so that cards and lists lie over the bar.
        tabs = Tabs(this, looks, root, ::around, { directions(null, null) }, ::select, ::recreate)
        sheet = PlaceSheet(this, looks, ::directions, { leg, way -> find.ride(leg, way, ::select) }) { clearMap(); nearby.resume() }
        root.addView(sheet.view, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(8), 0, dp(8), dp(8)) })
        nearby = NearbyPanel(this, looks, root, { map }, ::here, { found -> marked = found; line = null; redraw() }, ::select) { directions(null, it) }
        // The card grows as its picture and nearby landmark arrive, so the pin is looked after each time it does.
        sheet.view.addOnLayoutChangeListener { card, _, top, _, _, _, oldTop, _, _ ->
            if (top != oldTop) { card.removeCallbacks(clearPin); card.postDelayed(clearPin, 400) }
        }
        chooser = Chooser(this, looks, root, { map }) { on ->
            if (routes.shown) routes.aside(on) else {
                // The pin of whatever was open before would be taken for the one being placed.
                if (on) { sheet.hide(); clearMap() }
                chrome(!on)
            }
        }
        find = SearchScreen(this, looks, root, ::here, { if (it != null) { sheet.hide(); nearby.hide(); chrome(true) }; drawRoute(it, dp(150), dp(140)) }) { then -> chooser.open { then(it) } }
        routes = RouteScreen(this, looks, root, find, ::here, ::drawRoute, ::guide, ::corner) { clearMap() }
        navigator = Navigator(this, root, looks, { map }, { draw(it) }) {
            clearMap()
        }
        setContentView(root)
        keepClearOfBars(window, root, ground(), !looks.dark)
        if (!MapStore.ready(this)) offerDownload(this, looks, root) { drawMap() }
    }

    /** The everyday categories under the search box; the rest are under Nearby. */
    private fun chips() = LinearLayout(this).apply {
        setPadding(looks.dp(2), looks.dp(8), looks.dp(2), looks.dp(6))
        CATEGORIES.forEach { category ->
            val chip = looks.pill("").apply {
                text = Art.lead(this@MapActivity, category.art, t(category.english, category.rw), 17)
                elevation = looks.dp(2).toFloat()
                setOnClickListener { around(category) }
            }
            addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
        }
    }

    private fun ground() = if (looks.dark) 0xFF1A1924.toInt() else 0xFFF4F2ED.toInt()

    private fun drawMap() {
        val style = runCatching {
            assets.open(if (looks.dark) "map-dark.json" else "map-light.json").bufferedReader().use { it.readText() }
                .replace("asset://map/rwanda.pmtiles", "file://${MapStore.tiles(this).absolutePath}")
                .replace("asset://map/cover.pmtiles", "file://${MapStore.cover(this).absolutePath}")
                .replace("asset://map/more.geojson", "file://${MapStore.more(this).absolutePath}")
                .replace("asset://map/terrain.pmtiles", "file://${MapStore.terrain(this).absolutePath}")
        }.getOrNull() ?: return
        map?.setStyle(Style.Builder().fromJson(style)) {
            PoiIcons.add(this, it, looks.dark)
            if (!prefs.getBoolean("hills", true)) it.removeLayer("hills")
            if (Satellite.on(this)) Satellite.lay(this, it)
            ready = true
            showMe(it)
        }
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

    internal lateinit var mine: SendMine
    internal lateinit var tools: MapTools

    private val locate by lazy { Locate(this, { map }, mine) }

    internal fun toMe() {
        standingAt?.let { return locate.show(it.first, it.second, null) }
        // Asks for the permission if it is not given yet, and draws the dot once it is.
        map?.style?.let(::showMe)
        if (allowed()) locate.start()
    }

    internal fun move(lat: Double, lon: Double, zoom: Double) {
        map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom))
    }

    /** A tap on something drawn on the map opens its card; a tap on bare map closes it. */
    private fun tapped(at: LatLng): Boolean {
        val loaded = map ?: return false
        val point = loaded.projection.toScreenLocation(at)
        val reach = looks.dp(14).toFloat()
        val box = RectF(point.x - reach, point.y - reach, point.x + reach, point.y + reach)
        if (routes.shown) return false
        val hit = loaded.queryRenderedFeatures(box, "bus-dot", "bus-name", "poi-dot", "more-dot", "more-minor", "major-dot", "place-name", "community-dot").firstOrNull { it.hasProperty("name") }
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
            val known = runCatching { Community.known(applicationContext, lat, lon, name) }.getOrNull()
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
            // Named by its address, as far as there is one; else by what is beside it.
            val address = fullAddress(applicationContext, lat, lon)
            val name = address.split(", ").take(2).joinToString(", ").ifEmpty { null }
                ?: near?.let { t("Near ${it.name}", "Hafi ya ${it.name}") } ?: t("Dropped pin", "Aho wahisemo")
            runOnUiThread { select(Spot(name, "", "pin", lat, lon, street = address)) }
        }
    }

    /** One place: a pin on it, the camera over it and its card. */
    internal fun select(spot: Spot) {
        SavedPlaces.looked(this, spot)
        marked = listOf(spot)
        line = null
        border = emptyList()
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(spot.lat, spot.lon), 16.0), 300)
        open(spot)
        outline(spot)
    }

    private val clearPin = Runnable { map?.let { m -> carded()?.let { keepAbove(m, view, sheet.view, it, looks.dp(140)) } } }

    /** The one place whose card is open, unless it is an area or plot that is fitted whole. */
    internal fun carded(): LatLng? = marked.singleOrNull()
        ?.takeIf { sheet.shown && line == null && it.kind !in setOf("sector", "district", "umudugudu", "plot") }?.let { LatLng(it.lat, it.lon) }

    /** A village, sector or district is shown whole, with its edge drawn. A dropped pin gets its village's edge. */
    private fun outline(spot: Spot) {
        thread {
            val found = if (spot.kind == "pin") Areas.at(applicationContext, spot.lat, spot.lon)?.second else Areas.outline(applicationContext, spot)
            runOnUiThread {
                // Something else may have been chosen while it was read.
                if (found == null || marked != listOf(spot)) return@runOnUiThread
                border = found
                redraw()
                // The map stays where it was pressed; a search result is fitted whole.
                if (spot.kind != "pin") sheet.view.post { fit(whole(found), looks.dp(130), sheet.view.height + looks.dp(24)) }
            }
        }
    }

    private fun open(spot: Spot) {
        nearby.hide()
        tabs.close()
        redraw()
        // The card takes the bottom of the screen; the corner buttons would peek out from behind it.
        side.visibility = android.view.View.GONE
        sheet.show(spot, here())
        // Once the camera has arrived; a card as tall as the last one would not be noticed below.
        sheet.view.postDelayed(clearPin, 700)
    }

    /** The directions screen takes over from the search box and the card. */
    internal fun directions(from: Spot?, to: Spot?) {
        nearby.forget()
        sheet.hide()
        nearby.hide()
        chrome(false)
        routes.open(from, to)
    }

    internal fun around(category: Category) {
        tabs.close()
        sheet.hide()
        nearby.search(category)
    }

    internal fun listed(spots: List<Spot>, words: String) {
        tabs.close()
        sheet.hide()
        nearby.results(spots, words, PlaceSearch.searchedKinds(words), PlaceSearch.searchedAround(words))
    }

    /** The search box, corner buttons and bar, hidden while directions have the screen. */
    private fun chrome(on: Boolean) {
        val visible = if (on) android.view.View.VISIBLE else android.view.View.GONE
        tabs.close()
        header.visibility = visible
        side.visibility = visible
        tools.scale.visibility = visible
        tabs.bar.visibility = visible
    }

    private fun clearMap() {
        chrome(true)
        nearby.hide()
        marked = emptyList()
        line = null
        redraw()
    }

    private fun redraw() {
        val loaded = map?.also { find.banner.drawing(line) } ?: return
        loaded.clear()
        // An edge belongs to the one place shown; anything else on the map has none.
        if (marked.size != 1 || line != null) border = emptyList()
        for (ring in border) {
            val points = (0 until ring.size / 2).map { LatLng(ring[it * 2], ring[it * 2 + 1]) }
            loaded.addPolyline(PolylineOptions().addAll(points).color(looks.accent).width(3f))
        }
        if (routes.shown && line != null) others.forEach { at ->
            val points = (0 until at.size / 2).map { LatLng(at[it * 2], at[it * 2 + 1]) }
            loaded.addPolyline(PolylineOptions().addAll(points).color(0xFF9A98A8.toInt()).width(6f))
        }
        line?.let { at ->
            val points = loaded.way(at, looks.accent)
            // Where a way begins and ends, said on the map. A bus number drawn from a stop's card is not a journey.
            if (!sheet.shown && points.size > 1) listOf(
                Triple(points.first(), 0xFF1E8E5A.toInt(), t("Start", "Aho uhera")),
                Triple(points.last(), 0xFFD93025.toInt(), t("Arrive", "Aho ujya")),
            ).forEach { (where, fill, words) ->
                loaded.addMarker(MarkerOptions().position(where).icon(IconFactory.getInstance(this).fromBitmap(looks.drop(fill, words))))
            }
        }
        // Many places get small dots, one place a pin.
        val pin = IconFactory.getInstance(this).fromBitmap(if (marked.size > 1) looks.dot() else looks.pin())
        val named = if (marked.size > 1) toName(marked) else emptySet()
        marked.forEachIndexed { at, spot ->
            // The first few answers carry their names, so that the map can be read without the list.
            val icon = if (at in named) IconFactory.getInstance(this).fromBitmap(looks.drop(looks.accent, short(spot.name))) else pin
            loaded.addMarker(MarkerOptions().position(LatLng(spot.lat, spot.lon)).title(spot.name).icon(icon))
        }
    }

    /** A bus number's way, drawn from the card of a stop. */
    private fun draw(points: DoubleArray?) {
        nearby.hide()
        line = points
        redraw()
        if (points != null && sheet.shown) sheet.view.post { fit(points, looks.dp(130), (sheet.view.height + looks.dp(24)).coerceAtMost(view.height * 3 / 5)) }
    }

    /** A way on the directions screen, fitted between its two panels. */
    private fun drawRoute(points: DoubleArray?, above: Int, below: Int, also: List<DoubleArray> = emptyList()) {
        line = points
        others = also
        marked = emptyList()
        redraw()
        if (points != null) fit(points, above, below)
    }

    /** One corner of the way shown on the directions screen, close up, in the map left above its list. */
    private fun corner(lat: Double, lon: Double, below: Int) {
        marked = listOf(Spot("", "", "pin", lat, lon))
        redraw()
        fit(doubleArrayOf(lat - 0.0007, lon - 0.0007, lat + 0.0007, lon + 0.0007), 0, below)
    }

    private fun fit(points: DoubleArray, above: Int, below: Int) {
        if (points.size < 4) return
        val all = (0 until points.size / 2).map { LatLng(points[it * 2], points[it * 2 + 1]) }
        // Panels that leave no map between them would be refused, so some is always kept.
        val room = view.height - looks.dp(120)
        val under = below.coerceAtMost(room - above.coerceAtMost(room / 2))
        map?.frame(LatLngBounds.Builder().includes(all).build(), looks.dp(48), above.coerceAtMost(room / 2), looks.dp(48), under)
    }

    internal fun guide(spot: Spot, by: By, prefer: Prefer = Prefer.Fastest, via: Spot? = null) {
        nearby.hide()
        sheet.hide()
        chrome(false)
        navigator.start(spot, by, prefer, via)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            navigator.stop() -> Unit
            find.shown -> find.close()
            chooser.shown -> chooser.close()
            routes.shown -> routes.close()
            tabs.shown -> tabs.close()
            sheet.shown -> { sheet.hide(); clearMap(); nearby.resume() }
            nearby.shown -> clearMap()
            else -> super.onBackPressed()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    /** A location another app sent here: its house is shown with its card, ready to go to. */
    internal fun open(intent: Intent?) {
        if (intent == null) return
        val text = handedOver(intent) ?: return
        val spot = spotIn(text)
        if (spot == null) {
            Toast.makeText(this, t("No place in Rwanda found in that. Ask them to send their location.", "Nta hantu mu Rwanda habonetsemo. Musabe akoherereze aho ari."), Toast.LENGTH_LONG).show()
            return
        }
        if (!MapStore.ready(this) || intent.getBooleanExtra(OPENED, false)) return
        // Once is enough: a redrawn screen must not open it again. An extra, so the intent still counts as the same one.
        intent.putExtra(OPENED, true)
        chooser.close()
        navigator.stop()
        if (routes.shown) routes.close()
        find.close()
        FindIt.received(this, spot.first, spot.second, text); pinned(spot.first, spot.second)
    }

    override fun onStart() { super.onStart(); view.onStart() }
    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { if (::mine.isInitialized) locate.stop(); view.onPause(); super.onPause() }
    override fun onStop() { view.onStop(); super.onStop() }
    override fun onDestroy() { navigator.close(); view.onDestroy(); super.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); view.onSaveInstanceState(outState) }

    private companion object {
        fun short(name: String) = if (name.length > 18) name.take(17).trimEnd() + "…" else name
        const val OPENED = "rw.itunda.maps.opened"
    }
}
