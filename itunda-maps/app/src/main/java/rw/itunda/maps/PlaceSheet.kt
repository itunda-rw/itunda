package rw.itunda.maps

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

private fun byName(by: By) = when (by) { By.Moto -> t("Moto", "Moto"); By.Drive -> t("Car", "Imodoka"); By.Walk -> t("Walk", "Amaguru") }

/** The card for one place: what it is, how long it takes by moto, car and foot, and a button to be guided there. */
class PlaceSheet(
    private val context: Context,
    private val looks: MapLooks,
    private val draw: (DoubleArray?) -> Unit,
    private val guide: (Spot, By) -> Unit,
    private val startFrom: (Spot) -> Unit,
    private val closed: () -> Unit,
) {
    val view = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(20), looks.dp(16), looks.dp(20), looks.dp(16))
        background = looks.rounded(looks.card, 24)
        elevation = looks.dp(8).toFloat()
        visibility = View.GONE
        isClickable = true
    }
    private var spot: Spot? = null
    private var by = By.Moto

    val shown get() = view.visibility == View.VISIBLE

    /** For the tests: the ways found for the place on the card. */
    internal var found: Map<By, Way> = emptyMap()
        private set

    private fun text(words: CharSequence, size: Float, color: Int) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
    }

    private fun button(words: CharSequence, main: Boolean = false, tap: () -> Unit) =
        looks.pill("", 15f, if (main) looks.accent else looks.soft, if (main) looks.onAccent else looks.text).apply {
            text = words
            elevation = 0f
            setPadding(looks.dp(16), looks.dp(12), looks.dp(16), looks.dp(12))
            setOnClickListener { tap() }
        }

    private fun after(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(top) }

    private fun row(vararg views: View) = LinearLayout(context).apply {
        views.forEach { addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) }) }
    }

    fun hide() {
        spot = null
        view.visibility = View.GONE
    }

    /** [from] is where the way starts; [fromName] is set when that is a chosen place rather than the phone. */
    fun show(place: Spot, from: Pair<Double, Double>?, fromName: String?) {
        spot = place
        found = emptyMap()
        view.removeAllViews()
        view.visibility = View.VISIBLE
        val head = LinearLayout(context).apply { gravity = Gravity.TOP }
        head.addView(text(place.name, 21f, looks.text).apply { paint.isFakeBoldText = true }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(looks.pill("✕", fill = looks.soft).apply { elevation = 0f; setOnClickListener { hide(); closed() } })
        view.addView(head)
        val far = from?.let { distance(PlaceSearch.meters(it.first, it.second, place.lat, place.lon)) }
        view.addView(text(listOfNotNull(kindName(place.kind).ifEmpty { null }, place.english.ifEmpty { null }, far).joinToString(" · "), 14f, looks.faint))
        view.addView(saveRow(place), after(10))
        val ways = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        ways.addView(
            text(
                if (from == null) t("Allow location, or choose a starting place.", "Emera location, cyangwa uhitemo aho uhera.")
                else Art.lead(context, "face-think", t("Finding the way…", "Ndashaka inzira…"), 22),
                14f, looks.faint,
            ),
        )
        view.addView(ways, after(10))
        view.addView(row(button(t("Start from here", "Hera hano")) { startFrom(place) }, button(t("Share", "Sangiza")) { share(place) }), after(10))
        if (from == null) return
        thread {
            val result = runCatching {
                val router = MapStore.router(context)
                By.entries.mapNotNull { by -> router?.route(from.first, from.second, place.lat, place.lon, by)?.let { by to it } }.toMap()
            }.getOrDefault(emptyMap())
            view.post { if (spot == place) offer(place, result, ways, fromName) }
        }
    }

    private fun offer(place: Spot, result: Map<By, Way>, into: LinearLayout, fromName: String?) {
        found = result
        into.removeAllViews()
        if (result.isEmpty()) {
            into.addView(text(Art.lead(context, "face-sad", t("No way found on the map.", "Nta nzira ibonetse ku ikarita."), 22), 14f, looks.faint))
            return
        }
        if (by !in result) by = result.keys.first()
        val way = result.getValue(by)
        // Three share the width, the name over the time, so that none is ever squeezed.
        val choices = LinearLayout(context)
        result.forEach { (kind, one) ->
            val choice = button("${byName(kind)}\n${duration(one.seconds)}", kind == by) { by = kind; offer(place, result, into, fromName) }
            choice.gravity = Gravity.CENTER
            choice.setPadding(looks.dp(6), looks.dp(10), looks.dp(6), looks.dp(10))
            choices.addView(choice, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = looks.dp(6) })
        }
        into.addView(choices)
        val start = fromName?.let { t("from $it", "uvuye $it") } ?: t("from where you are", "uvuye aho uri")
        into.addView(text("${distance(way.meters)} $start · ${t("estimate, without traffic", "ni ukugereranya, nta mbogamizi zo mu muhanda")}", 13f, looks.faint), after(8))
        // Guidance follows the phone, so it is only offered from where the phone is.
        if (fromName == null) into.addView(button(t("Start guidance", "Tangira"), main = true) { guide(place, by) }.apply { gravity = Gravity.CENTER }, after(10))
        draw(way.line)
    }

    private fun share(place: Spot) {
        val link = "https://www.openstreetmap.org/?mlat=${place.lat}&mlon=${place.lon}#map=18/${place.lat}/${place.lon}"
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${place.name}\n$link")
        context.startActivity(Intent.createChooser(send, t("Share", "Sangiza")))
    }

    private fun saveRow(place: Spot): LinearLayout {
        val row = LinearLayout(context)
        fun fill() {
            row.removeAllViews()
            val on = SavedPlaces.tags(context, place)
            listOf(
                SavedPlaces.STAR to t("Save", "Bika"), SavedPlaces.HOME to t("Home", "Mu rugo"), SavedPlaces.WORK to t("Work", "Ku kazi"),
            ).forEach { (tag, words) ->
                val chosen = tag in on
                val chip = looks.pill("", 13f, if (chosen) looks.soft else looks.card, if (chosen) looks.accent else looks.faint)
                chip.text = Art.lead(context, SavedPlaces.art(tag), words, 16)
                chip.elevation = 0f
                chip.setOnClickListener { SavedPlaces.toggle(context, tag, place); fill() }
                row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
            }
        }
        fill()
        return row
    }
}
