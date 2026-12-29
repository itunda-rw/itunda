package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.concurrent.thread
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.engine.LocationEngineDefault
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/** Turn-by-turn guidance on the map screen: buttons to start, a banner, his voice. Only while the map is open. */
class Navigator(
    private val activity: Activity,
    root: FrameLayout,
    private val looks: MapLooks,
    private val map: () -> MapLibreMap?,
    private val draw: (DoubleArray) -> Unit,
    private val ended: () -> Unit,
) {
    private val korean = activity.getSharedPreferences("jason", Activity.MODE_PRIVATE).getBoolean("korean", true)
    private val manager = activity.getSystemService(LocationManager::class.java)
    private var speaker: Speaker? = null
    private var target: Spot? = null
    private var how = By.Walk
    private var guide: Guide? = null
    private var listener: LocationListener? = null
    private var finding = false
    private var found = 0L
    /** For the tests: positions are made up, so the phone's own are not listened to. */
    internal var pretending = false

    // The next turn across the top, and what is left along the bottom.
    private val arrow = TurnArrow(activity, looks.accent)
    private val gap = text(30f, looks.text).apply { paint.isFakeBoldText = true }
    private val road = text(16f, looks.faint)
    private val banner = card(Gravity.CENTER_VERTICAL).apply {
        addView(arrow, LinearLayout.LayoutParams(looks.dp(52), looks.dp(52)))
        addView(
            LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(gap); addView(road) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = looks.dp(16) },
        )
    }
    private val arrival = text(22f, looks.text).apply { paint.isFakeBoldText = true }
    private val rest = text(15f, looks.faint)
    private val end = looks.pill(if (korean) "안내 끝" else "Stop", 16f, looks.accent, looks.onAccent)
        .apply { setOnClickListener { stop() } }
    private val footer = card(Gravity.CENTER_VERTICAL).apply {
        addView(
            LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(arrival); addView(rest) },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        addView(end)
    }

    init {
        root.addView(banner, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(looks.dp(10), looks.dp(10), looks.dp(10), 0) })
        root.addView(footer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(looks.dp(10), 0, looks.dp(10), looks.dp(10)) })
    }

    private fun text(size: Float, color: Int) = TextView(activity).apply { textSize = size; setTextColor(color) }

    private fun card(align: Int) = LinearLayout(activity).apply {
        gravity = align
        setPadding(looks.dp(20), looks.dp(14), looks.dp(20), looks.dp(14))
        background = looks.rounded(looks.card, 22)
        elevation = looks.dp(8).toFloat()
        visibility = View.GONE
    }

    /** Tilts the map, stands the buildings up and turns it so that ahead is up; or puts it all back. */
    private fun perspective(on: Boolean) {
        val loaded = map() ?: return
        marker(loaded)?.let {
            // An arrow that shows only the positions guidance has accepted; afterwards the plain dot again.
            it.renderMode = if (on) RenderMode.GPS else RenderMode.NORMAL
            it.locationEngine = if (on) null else LocationEngineDefault.getDefaultLocationEngine(activity)
        }
        loaded.style?.getLayer("building-3d")?.setProperties(PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE))
        if (!on) {
            val flat = CameraPosition.Builder(loaded.cameraPosition).tilt(0.0).bearing(0.0).padding(0.0, 0.0, 0.0, 0.0)
            loaded.animateCamera(CameraUpdateFactory.newCameraPosition(flat.build()), 400)
        }
    }

    /** The "you are here" mark, when the map screen has been allowed to show one. */
    private fun marker(loaded: MapLibreMap) = loaded.locationComponent.takeIf { it.isLocationComponentActivated }

    private fun mark(location: Location, heading: Double) {
        val loaded = map() ?: return
        marker(loaded)?.forceLocationUpdate(Location(location).apply { bearing = heading.toFloat() })
    }

    private fun follow(location: Location, heading: Double) {
        val loaded = map() ?: return
        val ahead = CameraPosition.Builder()
            .target(LatLng(location.latitude, location.longitude))
            .zoom(if (how == By.Walk) 17.8 else 16.8)
            .tilt(55.0)
            .bearing(heading)
            // Their own position low on the screen, so that most of what shows is ahead.
            .padding(0.0, activity.window.decorView.height * 0.4, 0.0, 0.0)
        loaded.animateCamera(CameraUpdateFactory.newCameraPosition(ahead.build()), 900)
    }

    fun start(spot: Spot, by: By) {
        stop()
        target = spot

        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            ended()
            return
        }
        if (LocationManager.GPS_PROVIDER !in manager.getProviders(true)) {
            ended()
            return show(if (korean) "위치(GPS)를 켜고 다시 눌러줘." else "Turn location (GPS) on and tap again.")
        }
        how = by
        guide = null
        found = 0L
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        footer.visibility = View.VISIBLE
        arrival.text = target?.name
        rest.text = ""
        perspective(true)
        show(if (korean) "GPS 잡는 중…" else "Waiting for GPS…")
        if (by == By.Drive) say(if (korean) "표지판이랑 신호를 먼저 따라줘." else "Road signs and signals come first.")
        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (!pretending) at(location)
            }
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) = show(if (korean) "GPS가 꺼졌어." else "GPS is off.")
        }.also { manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, it) }
    }

    /** A message in the banner, when there is no turn to show. */
    private fun show(words: String) {
        arrow.turn = null
        arrow.visibility = View.GONE
        gap.text = words
        gap.textSize = 18f
        road.visibility = View.GONE
        banner.visibility = View.VISIBLE
    }

    private fun show(step: Guide.Step) {
        arrow.visibility = View.VISIBLE
        arrow.turn = step.turn?.kind
        gap.textSize = 30f
        gap.text = MapActivity.distance(step.gap)
        road.visibility = View.VISIBLE
        road.text = step.turn?.let { turnWords(it, korean) } ?: if (korean) "목적지" else "destination"
        banner.visibility = View.VISIBLE
        val at = java.text.SimpleDateFormat("a h:mm", if (korean) Locale.KOREAN else Locale.ENGLISH)
            .format(java.util.Date(System.currentTimeMillis() + (step.seconds * 1000).toLong()))
        arrival.text = if (korean) "$at 도착" else "Arrive $at"
        rest.text = duration(step.seconds.coerceAtLeast(60.0), korean) + " · " + MapActivity.distance(step.left)
    }

    private fun say(words: String) {
        val voice = speaker ?: Speaker(activity.applicationContext, guiding = true).also { speaker = it }
        voice.speak(words, after = voice.speaking)
    }

    internal fun at(location: Location) {
        // A rough fix would announce turns in the wrong place.
        if (location.hasAccuracy() && location.accuracy > 40) return
        val current = guide ?: return find(location)
        val step = current.update(location.latitude, location.longitude)
        if (step.arrived || step.lost) show(step.banner) else {
            show(step)
            mark(location, step.heading)
            follow(location, step.heading)
        }
        step.say?.let(::say)
        // The banner says he has arrived; the button is left to close it.
        if (step.arrived) finish()
        if (step.lost) {
            guide = null
            find(location)
        }
    }

    /** The way from where they are now; also used again when they have left it. */
    private fun find(from: Location) {
        val to = target ?: return
        if (finding || System.currentTimeMillis() - found < 8_000) return
        finding = true
        val by = how
        thread {
            val way = runCatching { Directions.router(activity.applicationContext)?.route(from.latitude, from.longitude, to.lat, to.lon, by) }.getOrNull()
            activity.runOnUiThread {
                finding = false
                found = System.currentTimeMillis()
                // Stopped, or somewhere else was chosen, while it was thinking.
                if (listener == null || target != to || how != by) return@runOnUiThread
                if (way == null) {
                    show(if (korean) "가는 길을 못 찾았어." else "I can't find a way there.")
                    return@runOnUiThread
                }
                draw(way.line)
                guide = Guide(way, by, korean)
                val minutes = duration(way.seconds, korean)
                at(from)
                say(if (korean) "${to.name}까지 $minutes 정도야. 출발하자." else "About $minutes to ${to.name}. Let's go.")
            }
        }
    }

    /** Stops listening to the position. */
    private fun finish() {
        listener?.let { manager.removeUpdates(it) }
        listener = null
        guide = null
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Ends the guidance and gives the screen back. False when there was none. */
    fun stop(): Boolean {
        val was = footer.visibility == View.VISIBLE
        finish()
        banner.visibility = View.GONE
        footer.visibility = View.GONE
        if (was) perspective(false)
        speaker?.stop()
        if (was) ended()
        return was
    }

    fun close() {
        finish()
        speaker?.shutdown()
        speaker = null
    }
}
