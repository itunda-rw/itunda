package rw.itunda.maps

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import java.util.TimeZone
import kotlin.concurrent.thread
import kotlin.math.abs
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap

/** One category on the row under the search box. */
class Category(val art: String, val english: String, val rw: String, val kinds: Set<String>)

val CATEGORIES = listOf(
    Category("line-pin", "Moto", "Moto", setOf("motorcycle_taxi")),
    Category("transit", "Bus", "Bisi", setOf("bus_stop")),
    Category("restaurant", "Food", "Ibiryo", setOf("restaurant", "fast_food", "cafe")),
    Category("bank", "Bank & agents", "Banki na ajenti", setOf("bank", "atm", "money_transfer", "mobile_money_agent")),
    Category("face-mask", "Pharmacy", "Farumasi", setOf("pharmacy", "chemist")),
    Category("face-thermometer", "Health", "Ubuvuzi", setOf("hospital", "clinic", "doctors")),
    Category("line-mcar", "Fuel", "Lisansi", setOf("fuel")),
    Category("market", "Market", "Isoko", setOf("marketplace", "supermarket", "convenience")),
)

/** The nearest places of one kind: pins on the map and a list underneath. */
class NearbyPanel(
    private val context: Context,
    private val looks: MapLooks,
    root: FrameLayout,
    private val map: () -> MapLibreMap?,
    private val here: () -> Pair<Double, Double>?,
    private val mark: (List<Spot>) -> Unit,
    private val picked: (Spot) -> Unit,
    private val go: (Spot) -> Unit,
) {
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val title = TextView(context).apply { textSize = 13f; setTextColor(looks.faint); setPadding(looks.dp(18), looks.dp(8), looks.dp(18), looks.dp(4)) }
    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = looks.rounded(looks.card)
        elevation = looks.dp(6).toFloat()
        visibility = View.GONE
    }
    private val scroll = ScrollView(context).apply { addView(rows) }
    private var asked = 0

    /** For the tests, and for a tap on the handle: the list pulled up or let down. */
    internal var tall = false
        set(value) {
            field = value
            height(if (value) highest() else looks.dp(190))
        }

    private fun highest() = (context.resources.displayMetrics.heightPixels * 0.62).toInt()

    private fun height(pixels: Int) {
        scroll.layoutParams = scroll.layoutParams.apply { height = pixels }
    }

    val shown get() = list.visibility == View.VISIBLE

    /** For the tests: how many places are listed. */
    internal val count get() = rows.childCount

    /** The bar at the top of the list: drag it, or tap it. */
    @SuppressLint("ClickableViewAccessibility")
    private fun handle() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        minimumHeight = looks.dp(48)
        contentDescription = t("Pull the list up or down", "Zamura cyangwa umanure urutonde")
        addView(View(context).apply { background = looks.rounded(looks.faint, 2) }, LinearLayout.LayoutParams(looks.dp(36), looks.dp(4)).apply { topMargin = looks.dp(8) })
        addView(title, LinearLayout.LayoutParams(-1, -2))
        var from = 0f
        var was = 0
        var dragged = false
        setOnClickListener { tall = !tall }
        setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { from = event.rawY; was = scroll.height; dragged = false }
                MotionEvent.ACTION_MOVE -> {
                    val by = from - event.rawY
                    if (abs(by) > looks.dp(8)) dragged = true
                    if (dragged) height((was + by.toInt()).coerceIn(looks.dp(72), highest()))
                }
                MotionEvent.ACTION_UP -> if (!dragged) view.performClick() else tall = scroll.height > (looks.dp(190) + highest()) / 2
            }
            true
        }
    }

    init {
        list.addView(handle(), LinearLayout.LayoutParams(-1, -2))
        list.addView(scroll, LinearLayout.LayoutParams(-1, looks.dp(190)))
        root.addView(list, FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM).apply { setMargins(looks.dp(8), 0, looks.dp(8), looks.dp(8)) })
    }

    fun hide() {
        asked++
        list.visibility = View.GONE
    }

    fun search(category: Category) {
        val at = map()?.cameraPosition?.target ?: return
        val mine = ++asked
        thread {
            val app = context.applicationContext
            fun within(meters: Double) = runCatching { PlaceSearch.around(app, category.kinds, at.latitude, at.longitude, 30, meters) }.getOrDefault(emptyList())
            // Outside town the closest one can be a long way off.
            val found = within(3_000.0).ifEmpty { within(20_000.0) }
            rows.post { if (mine == asked) show(found, at) }
        }
    }

    private fun show(found: List<Spot>, at: LatLng) {
        mark(found)
        rows.removeAllViews()
        tall = false
        // How far from where they are when that is known and close by; otherwise from the middle of the map.
        val me = here()?.takeIf { PlaceSearch.meters(it.first, it.second, at.latitude, at.longitude) < 3_000 }
        val from = me ?: (at.latitude to at.longitude)
        val whose = if (me != null) t("you", "aho uri") else t("the map's centre", "hagati y'ikarita")
        title.text = if (found.isEmpty()) Art.lead(context, "face-sad", t("None on the map within 20 km", "Nta na kimwe kiri ku ikarita muri km 20"), 22)
        else t("${found.size} places, nearest to $whose first", "Ahantu ${found.size}, uhereye hafi ya $whose")
        found.sortedBy { PlaceSearch.meters(from.first, from.second, it.lat, it.lon) }.forEach { spot ->
            val away = distance(PlaceSearch.meters(from.first, from.second, spot.lat, spot.lon))
            rows.addView(row(spot, listOfNotNull(kindName(spot.kind).ifEmpty { null }, away).joinToString(" · ")))
        }
        list.visibility = View.VISIBLE
        if (found.isEmpty()) return
        val points = found.sortedBy { PlaceSearch.meters(from.first, from.second, it.lat, it.lon) }.take(8).map { LatLng(it.lat, it.lon) } + at
        map()?.animateCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(points).build(), looks.dp(40), looks.dp(160), looks.dp(40), looks.dp(250)), 300)
    }

    private fun words(text: CharSequence, size: Float, color: Int) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
    }

    private fun act(words: String, main: Boolean, tap: () -> Unit) =
        looks.pill(words, 13f, if (main) looks.accent else looks.soft, if (main) looks.onAccent else looks.text).apply {
            elevation = 0f
            minHeight = looks.dp(40)
            minWidth = looks.dp(56)
            setOnClickListener { tap() }
        }

    private fun row(spot: Spot, more: String) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(looks.dp(18), looks.dp(10), looks.dp(12), looks.dp(10))
        setOnClickListener { picked(spot) }
        val about = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        about.addView(words(spot.name, 16f, looks.text))
        // Rwanda's clock, wherever the phone thinks it is.
        val clock = Calendar.getInstance(TimeZone.getTimeZone("Africa/Kigali"))
        val open = openNow(spot.hours, (clock[Calendar.DAY_OF_WEEK] + 5) % 7, clock[Calendar.HOUR_OF_DAY] * 60 + clock[Calendar.MINUTE])
        if (open != null) about.addView(words(if (open) t("Open now", "Harafunguye") else t("Closed now", "Harafunze"), 13f, if (open) 0xFF1E8E5A.toInt() else looks.faint))
        about.addView(words(listOfNotNull(more, spot.street.ifEmpty { null }).joinToString(" · "), 13f, looks.faint))
        addView(about, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(8) })
        if (spot.phone.isNotEmpty()) addView(
            act(t("Call", "Hamagara"), false) {
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + spot.phone.substringBefore(';')))) }
            },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(6) },
        )
        addView(act(t("Go", "Genda"), true) { go(spot) })
    }
}
