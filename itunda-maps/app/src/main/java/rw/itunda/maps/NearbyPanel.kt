package rw.itunda.maps

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread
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
    private var asked = 0

    val shown get() = list.visibility == View.VISIBLE

    /** For the tests: how many places are listed. */
    internal val count get() = rows.childCount

    init {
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
            fun within(meters: Double) = runCatching { PlaceSearch.around(app, category.kinds, at.latitude, at.longitude, 12, meters) }.getOrDefault(emptyList())
            // Outside town the closest one can be a long way off.
            val found = within(3_000.0).ifEmpty { within(20_000.0) }
            rows.post { if (mine == asked) show(found, at) }
        }
    }

    private fun show(found: List<Spot>, at: LatLng) {
        mark(found)
        rows.removeAllViews()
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

    private fun row(spot: Spot, more: String) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(18), looks.dp(9), looks.dp(18), looks.dp(9))
        addView(TextView(context).apply { text = spot.name; textSize = 16f; setTextColor(looks.text) })
        addView(TextView(context).apply { text = more; textSize = 13f; setTextColor(looks.faint) })
        setOnClickListener { picked(spot) }
    }
}
