package rw.itunda.maps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
 * The address part of a place's card, the same for a shop as for a dropped pin: the number, the full address with a
 * copy of it, what is near, the plot's UPI from the land registry, and a way to say that the map is wrong.
 */
internal class AddressCard(private val context: Context, private val looks: MapLooks) {
    /** [written] is the card's own line for the place's street, put away when the full address says it. */
    fun add(card: LinearLayout, place: Spot, written: View?, current: () -> Boolean) {
        if (place.kind !in AREAS) address(card, place, written, current)
        if (place.kind !in AREAS) {
            line(card, t("Add or correct a place", "Ongeraho cyangwa ukosore ahantu"), 14f, looks.accent).setOnClickListener { Contribute.open(context, place) }
        }
        report(card, place)
    }

    private fun line(card: LinearLayout, words: String, size: Float, color: Int) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
        if (words.isEmpty()) visibility = View.GONE
        card.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(6) })
    }

    private fun TextView.say(words: String) {
        text = words
        visibility = View.VISIBLE
    }

    private fun address(card: LinearLayout, place: Spot, written: View?, current: () -> Boolean) {
        val stop = place.kind == "bus_stop"
        val number = line(card, "", 16f, looks.text).apply { paint.isFakeBoldText = true }
        val note = line(card, "", 12f, looks.faint)
        val full = line(card, "", 14f, looks.text)
        val copy = line(card, "", 14f, looks.accent)
        val near = line(card, "", 14f, looks.text)
        thread {
            val words = if (stop) null else Address.line(context, place)
            val street = runCatching { MapStore.router(context)?.streetAt(place.lat, place.lon) }.getOrNull().orEmpty()
            val area = Areas.at(context, place.lat, place.lon)?.first?.let(::address).orEmpty()
            val around = nearWords(context, place.lat, place.lon)
            card.post {
                if (!current()) return@post
                val label = words?.substringBefore(" · ")
                // A place searched by its number has it as its title already.
                if (label != null && label != place.name) number.say(label)
                if (words != null && " · " in words) note.say(t("Number estimated by itunda; the house may show another", "Nimero yagereranyijwe na itunda"))
                val whole = listOf(street, area).filter { it.isNotEmpty() }.joinToString(", ")
                // A dropped pin's card has it already.
                if (whole.isNotEmpty() && whole != place.street) full.say(whole)
                if (around.isNotEmpty()) near.say(around)
                if (place.street != whole && place.street.isNotEmpty() && place.street in whole) written?.visibility = View.GONE
                val text = copied(label, street, area)
                if (text.isEmpty()) return@post
                copy.say(t("Copy address", "Koporora aderesi"))
                copy.setOnClickListener {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("address", text))
                    val estimate = words != null && " · " in words
                    val said = if (estimate) t("Copied. The number is itunda's estimate.", "Byakoporowe. Nimero ni igereranyo rya itunda.") else t("Copied", "Byakoporowe")
                    Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (!stop && place.kind != "plot") upi(card, place)
    }

    private fun upi(card: LinearLayout, place: Spot) {
        val ask = line(card, t("Find this plot's UPI (uses internet)", "Shaka UPI y'iki kibanza (interineti)"), 14f, looks.accent)
        ask.setOnClickListener {
            ask.setOnClickListener(null)
            ask.text = t("Asking the land registry…", "Turabaza…")
            thread {
                val found = runCatching { Parcels.at(context, place.lat, place.lon) }
                card.post {
                    ask.text = found.fold(
                        { it?.let { plot -> "UPI ${plot.upi}" } ?: t("No registered plot found here", "Nta kibanza kibonetse") },
                        { t("Could not reach the land registry", "Ntibishobotse kubaza") + " (${it.javaClass.simpleName})" },
                    )
                }
            }
        }
        // With the plot lines on, someone is looking at land: the number comes without being asked for.
        if (PlotLines.on(context)) ask.performClick()
    }

    /** The map is made from OpenStreetMap, where anyone can leave a note for its mappers. */
    private fun report(card: LinearLayout, place: Spot) {
        line(card, t("Wrong or missing? Tell OpenStreetMap ↗", "Hari ikosa? Bwira OpenStreetMap ↗"), 13f, looks.faint).setOnClickListener {
            val page = Uri.parse("https://www.openstreetmap.org/note/new#map=19/${place.lat}/${place.lon}")
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page)) }
        }
    }
}
