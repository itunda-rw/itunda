package rw.itunda.maps

import android.Manifest
import android.app.Activity
import android.content.Intent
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

/** This close to the stop, in metres, counts as having made it. */
private const val AT_THE_STOP = 60.0

/** Guidance on the map screen: a banner and a voice. It needs the map open. */
class Navigator(
    private val activity: Activity,
    private val root: FrameLayout,
    private val looks: MapLooks,
    private val map: () -> MapLibreMap?,
    private val draw: (DoubleArray) -> Unit,
    private val ended: () -> Unit,
) {
    private val manager = activity.getSystemService(LocationManager::class.java)
    private var speaker: Voice? = null
    private var target: Spot? = null
    private var how = By.Walk
    private var prefer = Prefer.Fastest
    private var via: Spot? = null
    private var guide: Guide? = null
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
    private val then = text(14f, looks.faint)
    private val banner = card(Gravity.CENTER_VERTICAL).apply {
        addView(arrow, LinearLayout.LayoutParams(looks.dp(52), looks.dp(52)))
        addView(
            LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(gap); addView(road); addView(then) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = looks.dp(16) },
        )
    }
    private val aids = DrivingAids(activity, looks, root, ::say)
    private val arrival = text(22f, looks.text).apply { paint.isFakeBoldText = true }
    private val rest = text(15f, looks.faint)
    private val end = looks.pill(t("Stop", "Hagarika"), 16f, looks.accent, looks.onAccent)
        .apply { setOnClickListener { stop() } }
    /** For someone who is waiting: sends when one expects to arrive, and where one is. */
    private val tell = looks.pill(t("Share", "Sangiza"), 16f, looks.soft, looks.text).apply {
        elevation = 0f
        visibility = View.GONE
        setOnClickListener { sharing?.let { send(it) } }
    }
    /** What "Share" would send now; null until there is a time of arrival. */
    internal var sharing: String? = null
        private set(value) {
            field = value
            tell.visibility = if (value == null) View.GONE else View.VISIBLE
        }
    private val footer = card(Gravity.CENTER_VERTICAL).apply {
        addView(
            LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(arrival); addView(rest) },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        addView(tell, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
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
            // At once: an animation cut short by the next move would leave the map off centre, and pins under cards.
            loaded.moveCamera(CameraUpdateFactory.newCameraPosition(flat.build()))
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
            .zoom(if (how == By.Walk) 17.8 else 16.6)
            .bearing(heading)
            // Their own position low on the screen, so that most of what shows is ahead.
            .padding(0.0, activity.window.decorView.height * 0.4, 0.0, 0.0)
        loaded.animateCamera(CameraUpdateFactory.newCameraPosition(ahead.build()), 900)
    }

    fun start(spot: Spot, by: By, wanted: Prefer = Prefer.Fastest, stopAt: Spot? = null) {
        stop()
        target = spot
        via = stopAt

        if (!allowed()) return
        how = by
        prefer = wanted
        guide = null
        found = 0L
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        footer.visibility = View.VISIBLE
        arrival.text = target?.name
        rest.text = ""
        sharing = null
        perspective(true)
        if (by != By.Walk) aids.start(map())
        show(t("Waiting for GPS…", "Ndategereza GPS…"), "face-think")
        if (by == By.Drive) say(t("Road signs and signals come first.", "Banza ukurikize ibyapa n'amatara."))
        val source = listen()
        // Nothing at all after a while: say what helps, and keep listening.
        root.postDelayed({
            if (positions === source && !heardAny && !pretending) {
                show(t("No position yet. Try by a window or outside.", "Aho uri ntiharaboneka. Gerageza hanze."))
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
            show(t("Turn location on and tap again.", "Fungura location wongere ukande."))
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

    /** A message in the banner, when there is no turn to show. */
    private fun show(words: String, face: String = "face-worried") {
        arrow.turn = null
        arrow.visibility = View.GONE
        gap.text = Art.lead(activity, face, words, 28)
        gap.textSize = 18f
        road.visibility = View.GONE
        then.visibility = View.GONE
        banner.visibility = View.VISIBLE
    }

    private fun show(step: Guide.Step) {
        arrow.visibility = View.VISIBLE
        arrow.show(step.turn)
        gap.textSize = 30f
        gap.text = distance(step.gap)
        road.visibility = View.VISIBLE
        // With no turn to name, a banner that says more than "arrive" is the walk to the road or to the door.
        road.text = step.turn?.let { turnWords(it, Lang.rw).sentence() }
            ?: step.banner.substringAfter(" · ").let { if (it == "arrive" || it == "ugere aho ujya") t("Arrive", "Aho ujya") else it }
        then.visibility = if (step.then == null) View.GONE else View.VISIBLE
        then.text = step.then?.let { t("Then ", "Hanyuma ") + turnWords(it, Lang.rw) }.orEmpty()
        banner.visibility = View.VISIBLE
        val at = arrivalAt(step.seconds)
        arrival.text = t("Arrive $at", "Uragera $at")
        rest.text = duration(step.seconds) + " · " + distance(step.left)
    }

    private fun arrivalAt(seconds: Double) = java.text.SimpleDateFormat("HH:mm", Locale.ENGLISH)
        .apply { timeZone = java.util.TimeZone.getTimeZone("Africa/Kigali") }
        .format(java.util.Date(System.currentTimeMillis() + (seconds * 1000).toLong()))

    private fun send(words: String) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)
        activity.startActivity(Intent.createChooser(intent, t("Share", "Sangiza")))
    }

    private fun say(words: String) {
        (speaker ?: Voice(activity.applicationContext).also { speaker = it }).say(words)
    }

    internal fun at(location: Location) {
        heardAny = true
        if (location.hasAccuracy() && location.accuracy > SHARP) return rough(location)
        // Past the stop, a new way must not lead back to it.
        via?.let {
            if (PlaceSearch.meters(location.latitude, location.longitude, it.lat, it.lon) < AT_THE_STOP) {
                via = null
                say(t("You've reached your stop, ${it.name}.", "Wageze aho wanyuraga, ${it.name}."))
            }
        }
        val current = guide ?: return find(location)
        val step = current.update(location.latitude, location.longitude)
        sharing = if (step.arrived || step.lost) null else target?.let {
            onTheWay(it.name, arrivalAt(step.seconds), location.latitude, location.longitude)
        }
        if (step.arrived || step.lost) show(if (step.arrived) atTheDoor(step.banner) else step.banner, if (step.arrived) "face-party" else "face-think") else {
            show(step)
            mark(location, step.heading)
            if (aids.following) follow(location, step.heading)
            if (how != By.Walk) aids.update(location, step.at)
        }
        step.say?.let(::say)
        // The banner says he has arrived; the button is left to close it.
        if (step.arrived) finish()
        if (step.lost) {
            guide = null
            find(location)
        }
    }

    /** The banner on arriving, with the words for finding the door when there are any. */
    private fun atTheDoor(banner: String): String {
        val words = target?.let { FindIt.at(activity, it.lat, it.lon) }.orEmpty()
        return if (words.isEmpty()) banner else banner + "\n" + findLine(words)
    }

    /** Good enough to work out the way and say so, too rough to announce turns by. */
    private fun rough(location: Location) {
        val meters = location.accuracy.toInt()
        show(t("Rough position (±$meters m). Better outside.", "Aho uri ni hafi gusa (±$meters m). Hanze biba byiza."))
        mark(location, 0.0)
        if (guide == null) find(location)
    }

    /** For the tests. */
    internal val cameraWarning get() = aids.warning

    /** What the banner says, for the tests. */
    internal val words get() = gap.text.toString()

    /** The way from where they are now; also used again when they have left it. */
    private fun find(from: Location) {
        val to = target ?: return
        if (finding || System.currentTimeMillis() - found < 8_000) return
        finding = true
        val by = how
        val stop = via
        thread {
            val way = runCatching { MapStore.router(activity.applicationContext)?.trip(from.latitude to from.longitude, stop, to, by, prefer)?.withLandmarks(activity.applicationContext) }.getOrNull()
            activity.runOnUiThread {
                finding = false
                found = System.currentTimeMillis()
                // Stopped, or somewhere else was chosen, while it was thinking.
                if (positions == null || target != to || how != by) return@runOnUiThread
                if (way == null) {
                    show(t("I can't find a way there.", "Sinabonye inzira ijyayo."), "face-sad")
                    return@runOnUiThread
                }
                draw(way.line)
                if (by != By.Walk) aids.way(Cameras.along(Cameras.load(activity), way.line))
                guide = Guide(way, by, Lang.rw)
                val minutes = duration(way.seconds)
                at(from)
                say(t("About $minutes to ${to.name}. Let's go.", "Ni nk'$minutes kugera ${to.name}. Tugende."))
            }
        }
    }

    /** Stops listening to the position. */
    private fun finish() {
        aids.hide()
        positions?.stop()
        positions = null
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
        speaker?.close()
        speaker = null
    }
}
