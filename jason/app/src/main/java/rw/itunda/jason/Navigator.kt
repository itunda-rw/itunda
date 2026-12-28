package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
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
import kotlin.concurrent.thread
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/** Turn-by-turn guidance on the map screen: buttons to start, a banner, his voice. Only while the map is open. */
class Navigator(
    private val activity: Activity,
    root: FrameLayout,
    private val map: () -> MapLibreMap?,
    private val draw: (DoubleArray) -> Unit,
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

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun label(words: String, color: Int = 0xFF201E2E.toInt()) = TextView(activity).apply {
        text = words
        textSize = 17f
        gravity = Gravity.CENTER
        setTextColor(if (color == 0xFF201E2E.toInt()) 0xFFF9F8FF.toInt() else 0xFF1B1730.toInt())
        setPadding(dp(20), dp(14), dp(20), dp(14))
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(color) }
    }

    private val banner = label("").apply { textSize = 20f; visibility = View.GONE }
    private val buttons = LinearLayout(activity).apply { gravity = Gravity.CENTER; visibility = View.GONE }

    init {
        root.addView(buttons, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(36)) })
        root.addView(banner, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(104)) })
    }

    private fun button(words: String, color: Int, action: () -> Unit) {
        buttons.addView(label(words, color).apply { setOnClickListener { action() } }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
    }

    /** A place was chosen: offer to take them there. */
    fun offer(spot: Spot) {
        stop()
        target = spot
        buttons.removeAllViews()
        button(if (korean) "🚶 걸어서 안내" else "🚶 Walk", 0xFF8B7CF6.toInt()) { start(By.Walk) }
        button(if (korean) "🚗 차로 안내" else "🚗 Drive", 0xFF8B7CF6.toInt()) { start(By.Drive) }
        buttons.visibility = View.VISIBLE
    }

    @SuppressLint("MissingPermission")
    private fun start(by: By) {
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return
        }
        if (LocationManager.GPS_PROVIDER !in manager.getProviders(true)) {
            return show(if (korean) "위치(GPS)를 켜고 다시 눌러줘." else "Turn location (GPS) on and tap again.")
        }
        how = by
        guide = null
        found = 0L
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buttons.removeAllViews()
        button(if (korean) "안내 끝" else "Stop", 0xFF201E2E.toInt()) { stop() }
        show(if (korean) "GPS 잡는 중…" else "Waiting for GPS…")
        if (by == By.Drive) say(if (korean) "표지판이랑 신호를 먼저 따라줘." else "Road signs and signals come first.")
        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = at(location)
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) = show(if (korean) "GPS가 꺼졌어." else "GPS is off.")
        }.also { manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, it) }
    }

    private fun show(words: String) {
        banner.text = words
        banner.visibility = View.VISIBLE
    }

    private fun say(words: String) {
        val voice = speaker ?: Speaker(activity.applicationContext, guiding = true).also { speaker = it }
        voice.speak(words, after = voice.speaking)
    }

    private fun at(location: Location) {
        // A rough fix would announce turns in the wrong place.
        if (location.hasAccuracy() && location.accuracy > 40) return
        map()?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 17.0))
        val current = guide ?: return find(location)
        val step = current.update(location.latitude, location.longitude)
        show(step.banner)
        step.say?.let(::say)
        if (step.arrived) {
            end()
            buttons.visibility = View.GONE
        }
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
                show("${to.name} · ${MapActivity.distance(way.meters)} · $minutes")
                say(if (korean) "${to.name}까지 $minutes 정도야. 출발하자." else "About $minutes to ${to.name}. Let's go.")
            }
        }
    }

    private fun end() {
        listener?.let { manager.removeUpdates(it) }
        listener = null
        guide = null
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Ends the guidance. False when there was none. */
    fun stop(): Boolean {
        val was = listener != null
        end()
        banner.visibility = View.GONE
        buttons.visibility = View.GONE
        speaker?.stop()
        if (was) target?.let(::offer)
        return was
    }

    fun close() {
        end()
        speaker?.shutdown()
        speaker = null
    }
}
