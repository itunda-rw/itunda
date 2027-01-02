package rw.itunda.maps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** These cover ground: no one door, and so no number or plot of their own. */
private val AREAS = setOf(
    "city", "town", "suburb", "neighbourhood", "quarter", "village", "hamlet", "province", "district", "sector", "cell", "umudugudu", "street",
)

/**
 * What is copied when an address is: the number with its village and above, in a form that search reads back.
 * [number] is the address's first line without what is said about it; [area] is "X village, …, district".
 */
internal fun copied(number: String?, street: String, area: String): String = when {
    number == null -> listOf(street, area)
    // A village number's label names its village already, which the area does again; no street goes between them.
    number.startsWith("No. ") || number.startsWith("Nimero ") -> listOf(number.substringBefore(','), area)
    else -> listOf(number, area)
}.filter { it.isNotEmpty() }.joinToString(", ")

/**
 * The address part of a place's card, the same for a shop as for a dropped pin: the number and full address with a
 * copy of it, and what is near. Its actions (the plot's UPI, adding a place, saying the map is wrong) make the
 * card's second row of them.
 */
internal class AddressCard(private val context: Context, private val looks: MapLooks) {
    /** [written] is the card's own line for the place's street, put away when the full address says it. */
    fun add(card: LinearLayout, actions: LinearLayout, place: Spot, written: View?, current: () -> Boolean) {
        if (place.kind !in AREAS) {
            address(card, place, written, current)
            if (place.kind != "bus_stop" && place.kind != "plot") upi(card, actions, place)
            val correcting = place.kind != "pin" && place.kind != "plot"
            action(actions, if (correcting) t("Correct", "Kosora") else t("Add a place", "Ongeraho ahantu")) { Contribute.open(context, place) }
        }
        // The map is made from OpenStreetMap, where anyone can leave a note for its mappers.
        action(actions, t("Report ↗", "Menyesha ↗")) {
            val page = Uri.parse("https://www.openstreetmap.org/note/new#map=19/${place.lat}/${place.lon}")
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page)) }
        }.contentDescription = t("Wrong or missing? Tell OpenStreetMap", "Hari ikosa? Bwira OpenStreetMap")
    }

    private fun action(row: LinearLayout, words: String, tap: () -> Unit) = chip(words).apply {
        setOnClickListener { tap() }
        row.addView(this, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = looks.dp(6) })
    }

    private fun chip(words: String) = looks.pill(words, 13f, looks.soft, looks.text).apply {
        elevation = 0f
        minHeight = looks.dp(40)
        gravity = Gravity.CENTER
    }

    private fun words(size: Float, color: Int) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        visibility = View.GONE
    }

    private fun TextView.say(said: String) {
        text = said
        visibility = View.VISIBLE
    }

    private fun address(card: LinearLayout, place: Spot, written: View?, current: () -> Boolean) {
        val number = words(17f, looks.text).apply { paint.isFakeBoldText = true }
        val tag = words(11f, looks.faint).apply {
            background = looks.rounded(looks.soft, 6)
            setPadding(looks.dp(6), looks.dp(2), looks.dp(6), looks.dp(2))
            setOnClickListener {
                Toast.makeText(context, t("itunda worked this number out; the house may show another", "Nimero yagereranyijwe na itunda; inzu ishobora kugira indi"), Toast.LENGTH_LONG).show()
            }
        }
        val first = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        first.addView(number, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
        first.addView(tag)
        card.addView(first, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(10) })
        val full = words(14f, looks.text)
        val copy = chip(t("Copy", "Koporora")).apply { visibility = View.GONE }
        val second = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        second.addView(full, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(8) })
        second.addView(copy)
        card.addView(second, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(4) })
        val near = words(13f, looks.faint)
        card.addView(near, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(6) })
        val stop = place.kind == "bus_stop"
        thread {
            val found = if (stop) null else Address.line(context, place)
            val street = runCatching { MapStore.router(context)?.streetAt(place.lat, place.lon) }.getOrNull().orEmpty()
            val area = Areas.at(context, place.lat, place.lon)?.first?.let(::address).orEmpty()
            val around = nearWords(context, place.lat, place.lon)
            card.post {
                if (!current()) return@post
                val label = found?.substringBefore(" · ")
                // A place searched by its number has it as its title already.
                if (label != null && label != place.name) number.say(label)
                val estimate = found != null && " · " in found
                if (estimate) tag.say(t("estimated number", "nimero igereranyijwe"))
                val whole = listOf(street, area).filter { it.isNotEmpty() }.joinToString(", ")
                if (place.street.isNotEmpty() && place.street in whole) written?.visibility = View.GONE
                // The number's line names the street already.
                val below = if (label != null && street.isNotEmpty() && street in label) area else whole
                if (below.isNotEmpty() && (below != place.street || written?.visibility == View.GONE)) full.say(below)
                if (around.isNotEmpty()) near.say(around)
                val text = copied(label, street, area)
                if (text.isEmpty()) return@post
                copy.visibility = View.VISIBLE
                copy.setOnClickListener {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("address", text))
                    val said = if (estimate) t("Copied. The number is itunda's estimate.", "Byakoporowe. Nimero ni igereranyo rya itunda.") else t("Copied", "Byakoporowe")
                    Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun upi(card: LinearLayout, actions: LinearLayout, place: Spot) {
        val answer = words(14f, looks.text)
        card.addView(answer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(8) })
        fun show(said: String) {
            answer.say(said)
            // The details scroll: bring the answer into view.
            answer.post { answer.requestRectangleOnScreen(Rect(0, 0, answer.width, answer.height)) }
        }
        val ask = action(actions, t("Plot UPI", "UPI y'ikibanza")) {}
        ask.contentDescription = t("Find this plot's UPI (uses internet)", "Shaka UPI y'iki kibanza (interineti)")
        ask.setOnClickListener {
            ask.isEnabled = false
            show(t("Asking the land registry…", "Turabaza…"))
            thread {
                val found = runCatching { Parcels.at(context, place.lat, place.lon) }
                card.post {
                    ask.isEnabled = found.isFailure
                    show(found.fold(
                        { it?.let { plot -> "UPI ${plot.upi}" } ?: t("No registered plot found here", "Nta kibanza kibonetse") },
                        { t("Could not reach the land registry", "Ntibishobotse kubaza") + " (${it.javaClass.simpleName})" },
                    ))
                }
            }
        }
        // With the plot lines on, someone is looking at land: the number comes without being asked for.
        if (PlotLines.on(context)) ask.performClick()
    }
}
