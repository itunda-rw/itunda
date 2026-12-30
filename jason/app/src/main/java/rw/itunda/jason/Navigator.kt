package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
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
import org.maplibre.android.maps.MapLibreMap

private const val ROUGH_RIDE = 150f // metres; worse than this cannot tell one stop from the next

/** Guidance on the map screen: a banner and his voice. Turns need the map open; rides carry on behind it. */
class Navigator(
    private val activity: Activity,
    private val root: FrameLayout,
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
    private var riding: RideGuide? = null
    private var positions: Positions? = null
    private var heardAny = false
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

    /** Shows the arrow for guidance, or puts the dot and north back. The map stays flat either way. */
    private fun perspective(on: Boolean) {
        val loaded = map() ?: return
        // The plain dot gives way to the arrow, which only takes the positions guidance has accepted.
        marker(loaded)?.isLocationComponentEnabled = !on
        if (!on) loaded.style?.let(Heading::remove)
        if (!on) {
            val flat = CameraPosition.Builder(loaded.cameraPosition).bearing(0.0).padding(0.0, 0.0, 0.0, 0.0)
            loaded.animateCamera(CameraUpdateFactory.newCameraPosition(flat.build()), 400)
        }
    }

    /** The "you are here" mark, when the map screen has been allowed to show one. */
    private fun marker(loaded: MapLibreMap) = loaded.locationComponent.takeIf { it.isLocationComponentActivated }

    private fun mark(location: Location, heading: Double) {
        val style = map()?.style ?: return
        Heading.show(activity, style, looks.accent, location.latitude, location.longitude, heading)
    }

    private fun follow(location: Location, heading: Double) {
        val loaded = map() ?: return
        val ahead = CameraPosition.Builder()
            .target(LatLng(location.latitude, location.longitude))
            .zoom(if (how == By.Walk) 17.8 else 16.8)
            .bearing(heading)
            // Their own position low on the screen, so that most of what shows is ahead.
            .padding(0.0, activity.window.decorView.height * 0.4, 0.0, 0.0)
        loaded.animateCamera(CameraUpdateFactory.newCameraPosition(ahead.build()), 900)
    }

    fun start(spot: Spot, by: By) {
        stop()
        target = spot

        if (!allowed()) return
        how = by
        guide = null
        found = 0L
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        footer.visibility = View.VISIBLE
        arrival.text = target?.name
        rest.text = ""
        perspective(true)
        show(if (korean) "GPS 잡는 중…" else "Waiting for GPS…", "face-think")
        if (by == By.Drive) say(if (korean) "표지판이랑 신호를 먼저 따라줘." else "Road signs and signals come first.")
        val source = listen()
        // Nothing at all after a while: say what helps, and keep listening.
        root.postDelayed({
            if (positions === source && !heardAny && !pretending) {
                show(if (korean) "위치를 못 잡고 있어. 창가나 밖으로 나가줘." else "No position yet. Try by a window or outside.")
            }
        }, 15_000)
    }

    /** Permission and location switched on; asks or says what is missing. */
    private fun allowed(): Boolean {
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            ended()
            return false
        }
        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER) && !manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            ended()
            show(if (korean) "위치를 켜고 다시 눌러줘." else "Turn location on and tap again.")
            return false
        }
        return true
    }

    private fun listen(): Positions {
        heardAny = false
        val source = Positions(manager) { if (!pretending) at(it) }
        positions = source
        source.start()
        return source
    }

    /** Along a bus or train journey: what to take, how many stops are left, and a buzz before getting off. */
    fun ride(trip: Trip) {
        stop()
        if (!allowed()) return
        val guide = RideGuide(trip, System.currentTimeMillis(), korean)
        riding = guide
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        footer.visibility = View.VISIBLE
        arrival.text = java.text.SimpleDateFormat("a h:mm", if (korean) Locale.KOREAN else Locale.ENGLISH)
            .format(java.util.Date(System.currentTimeMillis() + (trip.seconds * 1000).toLong())) + if (korean) " 도착 예정" else " expected"
        rest.text = trip.rides.joinToString(" → ") { it.said }
        val first = guide.cue()
        RideService.start(activity.applicationContext, first.title, first.detail)
        say(first)
        listen()
        val tick = object : Runnable {
            override fun run() {
                if (riding !== guide) return
                say(guide.tick(System.currentTimeMillis()))
                root.postDelayed(this, 10_000)
            }
        }
        root.postDelayed(tick, 10_000)
    }

    private fun say(cue: Cue) {
        arrow.visibility = View.GONE
        gap.textSize = 21f
        gap.text = cue.title
        road.visibility = View.VISIBLE
        road.text = cue.detail
        banner.visibility = View.VISIBLE
        cue.say?.let(::say)
        val app = activity.applicationContext
        RideService.update(app, cue.title, cue.detail)
        if (cue.done) finish()
        // After finish, which clears the ride's notifications: the last "get off" has to stay.
        if (cue.buzz) RideService.alert(app, cue.title, cue.detail)
    }

    /** A message in the banner, when there is no turn to show. */
    private fun show(words: String, face: String = "face-worried") {
        arrow.turn = null
        arrow.visibility = View.GONE
        gap.text = Art.lead(activity, face, words, 28)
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
        heardAny = true
        riding?.let { ride ->
            if (location.hasAccuracy() && location.accuracy > ROUGH_RIDE) return
            map()?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 15.5), 700)
            return say(ride.at(location.latitude, location.longitude, System.currentTimeMillis()))
        }
        if (location.hasAccuracy() && location.accuracy > SHARP) return rough(location)
        val current = guide ?: return find(location)
        val step = current.update(location.latitude, location.longitude)
        if (step.arrived || step.lost) show(step.banner, if (step.arrived) "face-party" else "face-think") else {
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

    /** Good enough to work out the way and say so, too rough to announce turns by. */
    private fun rough(location: Location) {
        val meters = location.accuracy.toInt()
        show(if (korean) "위치가 대략적이야 (±${meters}m). 창가나 밖이면 정확해져." else "Rough position (±$meters m). Better by a window or outside.")
        mark(location, 0.0)
        if (guide == null) find(location)
    }

    /** What the banner says, for the tests. */
    internal val words get() = gap.text.toString()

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
                if (positions == null || target != to || how != by) return@runOnUiThread
                if (way == null) {
                    show(if (korean) "가는 길을 못 찾았어." else "I can't find a way there.", "face-sad")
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
        positions?.stop()
        positions = null
        guide = null
        if (riding != null) RideService.stop(activity.applicationContext)
        riding = null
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
