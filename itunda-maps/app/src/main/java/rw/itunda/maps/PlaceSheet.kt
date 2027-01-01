package rw.itunda.maps

import android.widget.EditText
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.TimeZone
import kotlin.concurrent.thread

/** The card for one place: what it is, how to reach it by phone or web, and From and To for directions. */
class PlaceSheet(
    private val context: Context,
    private val looks: MapLooks,
    private val directions: (Spot?, Spot?) -> Unit,
    private val line: (DoubleArray?) -> Unit,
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

    val shown get() = view.visibility == View.VISIBLE

    private fun text(words: CharSequence, size: Float, color: Int) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
    }

    private fun button(words: String, main: Boolean = false, tap: () -> Unit) =
        looks.pill(words, 15f, if (main) looks.accent else looks.soft, if (main) looks.onAccent else looks.text).apply {
            elevation = 0f
            setPadding(looks.dp(16), looks.dp(12), looks.dp(16), looks.dp(12))
            setOnClickListener { tap() }
        }

    private fun after(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(top) }

    fun hide() {
        spot = null
        view.visibility = View.GONE
    }

    fun show(place: Spot, from: Pair<Double, Double>?) {
        spot = place
        view.removeAllViews()
        view.visibility = View.VISIBLE
        val head = LinearLayout(context).apply { gravity = Gravity.TOP }
        head.addView(text(place.name, 21f, looks.text).apply { paint.isFakeBoldText = true }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(looks.pill("✕", fill = looks.soft).apply { elevation = 0f; setOnClickListener { hide(); closed() } })
        view.addView(head)
        photo(place)
        val far = from?.let { distance(PlaceSearch.meters(it.first, it.second, place.lat, place.lon)) }
        view.addView(text(listOfNotNull(kindName(place.kind).ifEmpty { null }, place.english.takeIf { it.isNotEmpty() && '/' !in it && it != place.name }, far).joinToString(" · "), 14f, looks.faint))
        if (place.street.isNotEmpty()) detail(place.street, looks.text) {}
        // Rwanda's clock, wherever the phone thinks it is.
        val clock = Calendar.getInstance(TimeZone.getTimeZone("Africa/Kigali"))
        val minute = clock[Calendar.HOUR_OF_DAY] * 60 + clock[Calendar.MINUTE]
        openNow(place.hours, (clock[Calendar.DAY_OF_WEEK] + 5) % 7, minute)?.let {
            detail(if (it) t("Open now", "Harafunguye") else t("Closed now", "Harafunze"), if (it) looks.accent else looks.faint) {}
        }
        if (place.hours.isNotEmpty()) detail(t("Hours", "Amasaha") + ": " + place.hours, looks.text) {}
        if (place.phone.isNotEmpty()) detail(t("Call", "Hamagara") + " " + place.phone, looks.accent) {
            open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + place.phone.substringBefore(';'))))
        }
        if (place.website.startsWith("http")) detail(t("Website", "Urubuga") + " ↗", looks.accent) { open(Intent(Intent.ACTION_VIEW, Uri.parse(place.website))) }
        if (place.kind == "pin" || place.kind == "plot") house(place)
        val naming = LinearLayout(context)
        view.addView(saveRow(place) { naming(naming, place, from) }, after(10))
        view.addView(naming)
        if (place.kind == "bus_stop") buses(place)
        val ends = LinearLayout(context)
        listOf(
            button(t("From here", "Uve hano")) { directions(place, null) },
            button(t("To here", "Ujye hano"), main = true) { directions(null, place) },
            button(t("Share", "Sangiza")) { share(place) },
        // Equal thirds, so that no word is left without room and broken in two.
        ).forEach {
            it.gravity = Gravity.CENTER
            it.setPadding(looks.dp(4), looks.dp(12), looks.dp(4), looks.dp(12))
            ends.addView(it, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = looks.dp(6) })
        }
        view.addView(ends, after(12))
    }

    /** What finds a house again: its number and what it is near; its plot number, if asked for and the server answers. */
    private fun house(place: Spot) {
        val near = text("", 14f, looks.text).apply { visibility = View.GONE }
        view.addView(near, after(6))
        val number = text("", 16f, looks.text).apply { visibility = View.GONE; paint.isFakeBoldText = true }
        view.addView(number, after(6))
        thread {
            val words = Address.line(context, place)
            // A place searched by its number has it as its title already: only whose number it is remains to say.
            val shown = words?.removePrefix(place.name)?.removePrefix(" · ")
            view.post { if (spot == place && !shown.isNullOrEmpty()) { number.text = shown; number.visibility = View.VISIBLE } }
        }
        thread {
            val words = nearWords(context, place.lat, place.lon)
            view.post { if (spot == place && words.isNotEmpty()) { near.text = words; near.visibility = View.VISIBLE } }
        }
        if (place.kind == "plot") return
        val ask = text(t("Find this plot's UPI (uses internet)", "Shaka UPI y'iki kibanza (interineti)"), 14f, looks.accent)
        ask.setOnClickListener {
            ask.setOnClickListener(null)
            ask.text = t("Asking the land registry…", "Turabaza…")
            thread {
                val found = runCatching { Parcels.at(context, place.lat, place.lon) }
                view.post {
                    ask.text = found.fold(
                        { it?.let { plot -> "UPI ${plot.upi}" } ?: t("No registered plot found here", "Nta kibanza kibonetse") },
                        { t("Could not reach the land registry", "Ntibishobotse kubaza") + " (${it.javaClass.simpleName})" },
                    )
                }
            }
        }
        view.addView(ask, after(6))
        // With the plot lines on, someone is looking at land: the number comes without being asked for.
        if (PlotLines.on(context)) ask.performClick()
    }

    /** A picture, when there is a free one of this very place, above what is written about it. */
    private fun photo(place: Spot) {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        view.addView(box)
        thread {
            val (photo, bytes) = Photos.of(context, place) ?: return@thread
            val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@thread
            view.post {
                if (spot != place) return@post
                val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(picture) }
                box.addView(image, LinearLayout.LayoutParams(-1, looks.dp(130)).apply { topMargin = looks.dp(8) })
                val credit = listOf(photo.author, photo.licence, "Wikimedia Commons").filter { it.isNotEmpty() }.joinToString(" · ")
                box.addView(text(credit, 11f, looks.faint).apply {
                    maxLines = 2
                    setOnClickListener { open(Intent(Intent.ACTION_VIEW, Uri.parse(photo.page))) }
                }, after(3))
            }
        }
    }

    private fun detail(words: String, color: Int, tap: () -> Unit) {
        view.addView(text(words, 14f, color).apply { setOnClickListener { tap() } }, after(6))
    }

    private fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }

    /** The numbers that call at this stop; tapping one draws the rest of its way. */
    private fun buses(place: Spot) {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        view.addView(box, after(10))
        thread {
            val legs = runCatching { MapStore.bus(context)?.calling(place.lat, place.lon) }.getOrNull().orEmpty()
            view.post {
                if (spot != place) return@post
                if (legs.isEmpty()) return@post box.addView(text(t("No bus numbers on the map for this stop.", "Nta nimero za bisi kuri iki cyapa."), 13f, looks.faint))
                val numbers = LinearLayout(context)
                val ahead = text("", 13f, looks.faint).apply { maxLines = 4 }
                legs.forEach { leg ->
                    numbers.addView(button(leg.number) {
                        val old = if (leg.year.isEmpty()) "" else " (${leg.year})"
                        ahead.text = "${leg.number}$old → " + leg.stops.drop(1).joinToString(", ") { it.name }
                        thread {
                            val way = followed(runCatching { MapStore.router(context) }.getOrNull(), leg.stops)
                            view.post { if (spot == place) line(way) }
                        }
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(6) })
                }
                box.addView(HorizontalScrollView(context).apply { addView(numbers) })
                box.addView(ahead, after(6))
            }
        }
    }

    private fun share(place: Spot) {
        val link = "https://www.openstreetmap.org/?mlat=${place.lat}&mlon=${place.lon}#map=18/${place.lat}/${place.lon}"
        thread {
            // What a driver can act on without the app: the address, the landmark, then a link to the spot.
            val words = listOf(place.name, Address.line(context, place).orEmpty(), fullAddress(context, place.lat, place.lon), nearWords(context, place.lat, place.lon), link).filter { it.isNotEmpty() }
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words.joinToString("\n"))
            view.post { open(Intent.createChooser(send, t("Share", "Sangiza"))) }
        }
    }

    /** Once saved, a place can be given the person's own name, which search then knows. */
    private fun naming(row: LinearLayout, place: Spot, from: Pair<Double, Double>?) {
        row.removeAllViews()
        if (SavedPlaces.tags(context, place).isEmpty()) return
        val own = SavedPlaces.ownName(context, place)
        val words = if (own.isEmpty()) t("✎ Give it your own name", "✎ Yihe izina ryawe") else t("✎ Rename “$own”", "✎ Hindura “$own”")
        row.addView(text(words, 14f, looks.accent).apply {
            setPadding(0, looks.dp(10), looks.dp(16), looks.dp(4))
            setOnClickListener {
                val field = EditText(context).apply { setText(own.ifEmpty { place.name }); setSingleLine(); selectAll() }
                AlertDialog.Builder(context).setTitle(t("What do you call it?", "Uyita ute?")).setView(field)
                    .setPositiveButton(t("Save", "Bika")) { _, _ -> rename(place, field.text.toString(), from) }
                    .setNegativeButton(t("Cancel", "Reka"), null).show()
            }
        })
    }

    private fun rename(place: Spot, words: String, from: Pair<Double, Double>?) {
        SavedPlaces.rename(context, place, words)
        show(place.copy(name = words.trim().take(60).ifEmpty { place.name }), from)
    }

    private fun saveRow(place: Spot, changed: () -> Unit): LinearLayout {
        val row = LinearLayout(context)
        fun fill() {
            row.removeAllViews()
            changed()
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
