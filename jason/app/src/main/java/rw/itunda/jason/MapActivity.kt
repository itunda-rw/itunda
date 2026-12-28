package rw.itunda.jason

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread
import org.maplibre.android.MapLibre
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

/** Jason's own map. Tiles, places and drawing are all inside the app: nothing is sent anywhere. */
class MapActivity : Activity() {
    private lateinit var view: MapView
    private var map: MapLibreMap? = null
    private lateinit var results: LinearLayout
    private lateinit var search: EditText
    @Volatile private var asked = ""
    private lateinit var navigator: Navigator
    /** Set once the map has drawn, for the tests. */
    @Volatile var ready = false
        private set

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        view = MapView(this)
        view.onCreate(savedInstanceState)
        search = EditText(this).apply {
            hint = "장소 검색 · Search"
            isSingleLine = true
            textSize = 17f
            setTextColor(0xFFF9F8FF.toInt())
            setHintTextColor(0xFFA5A1BD.toInt())
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = panel()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = look(s.toString())
            })
        }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(search, LinearLayout.LayoutParams(-1, -2))
            addView(results, LinearLayout.LayoutParams(-1, -2))
        }
        val credit = TextView(this).apply {
            text = "© OpenStreetMap contributors"
            textSize = 11f
            setTextColor(0xFFA5A1BD.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val root = FrameLayout(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(0xFF100F17.toInt())
            addView(view)
            addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(12), dp(12), 0) })
            addView(credit, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
        }
        navigator = Navigator(this, root, { map }, ::draw)
        setContentView(root)
        view.getMapAsync { loaded ->
            map = loaded
            loaded.uiSettings.isAttributionEnabled = false
            loaded.uiSettings.isLogoEnabled = false
            loaded.cameraPosition = CameraPosition.Builder().target(LatLng(37.5665, 126.9780)).zoom(11.0).build()
            if (MapStore.ready(this)) drawMap() else offerDownload(root)
        }
    }

    private fun drawMap() {
        val style = runCatching { style() }.getOrNull()
        if (style == null) {
            search.hint = "지도를 못 열었어 · The map couldn't open"
            return
        }
        map?.setStyle(Style.Builder().fromJson(style)) {
            ready = true
            showMe(it)
            show(intent)
        }
    }

    /** One button until the map is on the phone, showing how far the download has got. */
    private fun offerDownload(root: FrameLayout) {
        val button = TextView(this).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(0xFF1B1730.toInt())
            setPadding(dp(24), dp(16), dp(24), dp(16))
            background = panel().apply { setColor(0xFF8B7CF6.toInt()) }
        }
        root.addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val tick = object : Runnable {
            override fun run() {
                if (isDestroyed) return
                when (val state = MapStore.state(this@MapActivity)) {
                    MapStore.State.Missing -> button.text = "전국 지도 받기 · Download Korea"
                    MapStore.State.Failed -> button.text = "다시 받기 · Try again"
                    is MapStore.State.Running -> button.text = if (state.waiting) "인터넷 기다리는 중 · Waiting for internet"
                    else "받는 중 ${state.done / 1_000_000} / ${state.total / 1_000_000} MB"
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
            if (!MapStore.download(this)) button.text = "저장 공간이 2 GB 필요해 · Free 2 GB first"
        }
        tick.run()
    }

    /** The drawing rules, pointed at the downloaded tiles. */
    private fun style(): String = assets.open("map-style.json").bufferedReader().use { it.readText() }
        .replace("asset://map/korea.pmtiles", "file://${MapStore.tiles(this).absolutePath}")

    private fun panel() = GradientDrawable().apply {
        cornerRadius = dp(18).toFloat()
        setColor(0xFF201E2E.toInt())
    }

    private fun allowed() = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun here(): Location? {
        if (!allowed()) return null
        val manager = getSystemService(LocationManager::class.java)
        return manager.getProviders(true).mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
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

    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!navigator.stop()) super.onBackPressed()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        map?.style?.let { if (allowed()) showMe(it) }
    }

    private fun look(query: String) {
        asked = query
        if (query.isBlank()) return results.removeAllViews()
        val from = here()?.let { it.latitude to it.longitude }
        thread {
            val found = runCatching { PlaceSearch.find(applicationContext, query, from) }.getOrDefault(emptyList())
            runOnUiThread {
                if (query != asked) return@runOnUiThread
                results.removeAllViews()
                found.take(6).forEach { spot ->
                    val far = from?.let { " · " + distance(PlaceSearch.meters(it.first, it.second, spot.lat, spot.lon)) }.orEmpty()
                    results.addView(
                        TextView(this).apply {
                            text = "${spot.name}$far"
                            textSize = 16f
                            setTextColor(0xFFF9F8FF.toInt())
                            setPadding(dp(18), dp(12), dp(18), dp(12))
                            background = panel()
                            setOnClickListener { go(spot.name, spot.lat, spot.lon) }
                        },
                        LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) },
                    )
                }
            }
        }
    }

    private fun go(name: String, lat: Double, lon: Double) {
        asked = ""
        results.removeAllViews()
        search.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
        val target = LatLng(lat, lon)
        @Suppress("DEPRECATION")
        navigator.offer(Spot(name, "", "", lat, lon))
        map?.run {
            clear()
            addMarker(MarkerOptions().position(target).title(name))
            animateCamera(CameraUpdateFactory.newLatLngZoom(target, 16.0))
        }
    }

    private fun show(intent: Intent) {
        val name = intent.getStringExtra(NAME) ?: return
        go(name, intent.getDoubleExtra(LAT, 0.0), intent.getDoubleExtra(LON, 0.0))
        intent.getDoubleArrayExtra(LINE)?.let(::draw)
        val names = intent.getStringArrayExtra(MORE_NAMES) ?: return
        val at = intent.getDoubleArrayExtra(MORE_AT) ?: return
        @Suppress("DEPRECATION")
        names.forEachIndexed { i, other -> map?.addMarker(MarkerOptions().position(LatLng(at[i * 2], at[i * 2 + 1])).title(other)) }
    }

    /** The way there, with all of it in view. */
    @Suppress("DEPRECATION")
    private fun draw(line: DoubleArray) {
        map?.polylines?.forEach { map?.removePolyline(it) }
        val points = (0 until line.size / 2).map { LatLng(line[it * 2], line[it * 2 + 1]) }
        if (points.size < 2) return
        map?.run {
            addPolyline(PolylineOptions().addAll(points).color(0xFF8B7CF6.toInt()).width(6f))
            moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(points).build(), dp(48), dp(120), dp(48), dp(48)))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show(intent)
    }

    override fun onStart() { super.onStart(); view.onStart() }
    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { view.onPause(); super.onPause() }
    override fun onStop() { view.onStop(); super.onStop() }
    override fun onDestroy() { navigator.close(); view.onDestroy(); super.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); view.onSaveInstanceState(outState) }

    companion object {
        private const val NAME = "name"
        private const val LAT = "lat"
        private const val LON = "lon"
        private const val LINE = "line"
        private const val MORE_NAMES = "moreNames"
        private const val MORE_AT = "moreAt"

        fun open(context: Context, spot: Spot? = null, line: DoubleArray? = null, others: List<Spot> = emptyList()) {
            val intent = Intent(context, MapActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            spot?.let { intent.putExtra(NAME, it.name).putExtra(LAT, it.lat).putExtra(LON, it.lon) }
            line?.let { intent.putExtra(LINE, it) }
            if (others.isNotEmpty()) {
                intent.putExtra(MORE_NAMES, others.map { it.name }.toTypedArray())
                intent.putExtra(MORE_AT, others.flatMap { listOf(it.lat, it.lon) }.toDoubleArray())
            }
            context.startActivity(intent)
        }

        fun distance(meters: Double): String = if (meters < 1000) "${meters.toInt()} m" else "%.1f km".format(meters / 1000)
    }
}
