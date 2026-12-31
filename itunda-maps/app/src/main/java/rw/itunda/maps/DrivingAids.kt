package rw.itunda.maps

import android.app.Activity
import android.location.Location
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt
import org.maplibre.android.maps.MapLibreMap

/** A camera is shown from this far off, and said from a little nearer, in metres. */
private const val SHOWN = 500.0
private const val SAID = 350.0

/**
 * What a driver sees beside the guidance: their own speed, the next reported camera, and a button to come back
 * after looking around the map.
 */
class DrivingAids(
    private val activity: Activity,
    private val looks: MapLooks,
    root: FrameLayout,
    private val say: (String) -> Unit,
) {
    private val speed = badge(22f)
    private val camera = badge(15f)
    private val back = looks.pill(t("◎ Re-centre", "◎ Garuka"), 15f).apply { setOnClickListener { follow() } }
    private var ahead: List<OnTheWay> = emptyList()
    private val told = HashSet<Camera>()
    private var watching: MapLibreMap? = null

    /** False while they are looking around the map themselves. */
    var following = true
        private set

    init {
        // The warning sits above the speed, so that neither covers the other.
        val left = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            addView(camera, LinearLayout.LayoutParams(-2, -2))
            addView(speed, LinearLayout.LayoutParams(-2, -2).apply { topMargin = looks.dp(8) })
        }
        fun place(view: View, side: Int) = root.addView(
            view,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or side).apply { setMargins(looks.dp(14), 0, looks.dp(14), looks.dp(110)) },
        )
        place(left, Gravity.START)
        place(back, Gravity.END)
        hide()
    }

    private fun badge(size: Float) = looks.pill("", size).apply { gravity = Gravity.CENTER; paint.isFakeBoldText = true }

    private val moved = MapLibreMap.OnCameraMoveStartedListener { why ->
        if (why == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
            following = false
            back.visibility = View.VISIBLE
        }
    }

    private fun follow() {
        following = true
        back.visibility = View.GONE
    }

    fun start(map: MapLibreMap?) {
        hide()
        watching = map?.also { it.addOnCameraMoveStartedListener(moved) }
    }

    /** A new way to drive: which cameras stand along it. */
    fun way(found: List<OnTheWay>) {
        ahead = found
    }

    /** One position, [at] metres along the way. */
    fun update(location: Location, at: Double) {
        val kmh = if (location.hasSpeed()) (location.speed * 3.6).roundToInt() else null
        val next = ahead.firstOrNull { it.at > at - 20 }?.takeIf { it.at - at <= SHOWN }
        val over = kmh != null && next != null && next.camera.limit > 0 && kmh > next.camera.limit
        show(speed, kmh?.let { "$it\nkm/h" })
        speed.setTextColor(if (over) 0xFFD93025.toInt() else looks.text)
        show(camera, next?.let {
            val limit = if (it.camera.limit > 0) " · ${it.camera.limit} km/h" else ""
            t("Camera ", "Kamera ") + distance((it.at - at).coerceAtLeast(0.0)) + limit
        })
        if (next != null && next.at - at <= SAID && told.add(next.camera)) {
            val limit = next.camera.limit.takeIf { it > 0 }
            say(
                if (limit == null) t("Speed camera ahead.", "Imbere hari kamera.")
                else t("Speed camera ahead, $limit.", "Imbere hari kamera, $limit."),
            )
        }
    }

    private fun show(view: TextView, words: String?) {
        view.visibility = if (words == null) View.GONE else View.VISIBLE
        view.text = words.orEmpty()
    }

    /** For the tests: what the camera badge says. */
    internal val warning get() = camera.text.toString()

    fun hide() {
        watching?.removeOnCameraMoveStartedListener(moved)
        watching = null
        ahead = emptyList()
        told.clear()
        follow()
        speed.visibility = View.GONE
        camera.visibility = View.GONE
    }
}
