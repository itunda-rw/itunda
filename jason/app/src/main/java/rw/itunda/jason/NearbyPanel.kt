package rw.itunda.jason

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import kotlin.concurrent.thread

/**
 * Places of one kind around the middle of the map: pins, a list underneath with the nearest first, and
 * "search here again" once the map has been dragged somewhere else.
 */
class NearbyPanel(
    private val context: Context,
    private val looks: MapLooks,
    root: FrameLayout,
    /** The round buttons in the corner, lifted so that the list doesn't cover them. */
    private val side: View,
    private val map: () -> MapLibreMap?,
    private val here: () -> Pair<Double, Double>?,
    private val mark: (List<Spot>) -> Unit,
    private val picked: (Spot) -> Unit,
) {
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val title = TextView(context).apply { textSize = 13f; setTextColor(looks.faint); setPadding(looks.dp(18), looks.dp(12), looks.dp(18), looks.dp(4)) }
    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = looks.rounded(looks.card)
        elevation = looks.dp(6).toFloat()
        visibility = View.GONE
        addView(title)
        addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, looks.dp(190)))
    }
    private val again = looks.pill("↻ 이 지역에서 다시 검색", 14f, looks.accent, looks.onAccent).apply {
        visibility = View.GONE
        setOnClickListener { kinds?.let(::search) }
    }
    private var kinds: Set<String>? = null
    private var asked = 0

    val shown get() = list.visibility == View.VISIBLE

    /** For the tests: how many places are listed. */
    internal val count get() = rows.childCount

    init {
        root.addView(list, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(looks.dp(8), 0, looks.dp(8), looks.dp(8)) })
        root.addView(again, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = looks.dp(132) })
    }

    /** The map was dragged by hand: what is listed may no longer be what is on screen. */
    fun moved() {
        if (shown) again.visibility = View.VISIBLE
    }

    fun hide() {
        asked++
        list.visibility = View.GONE
        again.visibility = View.GONE
        side.translationY = 0f
    }

    fun search(wanted: Set<String>) {
        val at = map()?.cameraPosition?.target ?: return
        kinds = wanted
        again.visibility = View.GONE
        val mine = ++asked
        thread {
            val found = runCatching { PlaceSearch.around(context.applicationContext, wanted, at.latitude, at.longitude, 12) }.getOrDefault(emptyList())
            rows.post { if (mine == asked) show(found, at) }
        }
    }

    private fun show(found: List<Spot>, at: LatLng) {
        mark(found)
        rows.removeAllViews()
        // How far from where they are when that is known and close by; otherwise from the middle of the map.
        val me = here()?.takeIf { PlaceSearch.meters(it.first, it.second, at.latitude, at.longitude) < 3_000 }
        val from = me ?: (at.latitude to at.longitude)
        title.text = if (found.isEmpty()) Art.lead(context, "face-sad", "이 근처 3km 안에는 안 보여", 22) else "${found.size}곳 · ${if (me != null) "내 위치" else "지도 중심"}에서 가까운 순"
        found.sortedBy { PlaceSearch.meters(from.first, from.second, it.lat, it.lon) }.forEach { spot ->
            val away = MapActivity.distance(PlaceSearch.meters(from.first, from.second, spot.lat, spot.lon))
            rows.addView(row(spot, listOfNotNull(kindName(spot.kind).ifEmpty { null }, away).joinToString(" · ")))
        }
        list.visibility = View.VISIBLE
        list.post { if (shown) side.translationY = -list.height.toFloat() }
        if (found.isEmpty()) return
        val bounds = LatLngBounds.Builder().includes(found.take(8).map { LatLng(it.lat, it.lon) } + at).build()
        map()?.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, looks.dp(40), looks.dp(160), looks.dp(40), looks.dp(250)), 300)
    }

    private fun row(spot: Spot, more: String) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(18), looks.dp(9), looks.dp(18), looks.dp(9))
        addView(TextView(context).apply { text = spot.name; textSize = 16f; setTextColor(looks.text) })
        addView(TextView(context).apply { text = more; textSize = 13f; setTextColor(looks.faint) })
        setOnClickListener { picked(spot) }
    }
}
