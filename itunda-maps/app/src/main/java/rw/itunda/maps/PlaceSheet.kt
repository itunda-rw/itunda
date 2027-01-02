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
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import java.util.TimeZone
import kotlin.concurrent.thread

/** The card for one place: what it is, how to reach it by phone or web, and From and To for directions. */
class PlaceSheet(
    private val context: Context,
    private val looks: MapLooks,
    private val directions: (Spot?, Spot?) -> Unit,
    /** A bus number pressed on a stop's card: its way from there, to be shown on the open map. */
    private val ride: (Leg, DoubleArray) -> Unit,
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
    /** What is written about the place. It scrolls, so that the card never grows over the map. */
    private var body = LinearLayout(context)

    val shown get() = view.visibility == View.VISIBLE

    private fun atMost(content: View, share: Float) = object : ScrollView(context) {
        override fun onMeasure(width: Int, height: Int) {
            val most = (resources.displayMetrics.heightPixels * share).toInt()
            super.onMeasure(width, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST))
        }
    }.apply { addView(content) }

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
        body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        view.addView(atMost(body, 0.27f))
        photo(place)
        // From another country the distance says nothing.
        val far = from?.let { PlaceSearch.meters(it.first, it.second, place.lat, place.lon) }?.takeIf { it < 500_000 }?.let(::distance)
        body.addView(text(listOfNotNull(kindName(place.kind).ifEmpty { null }, place.english.takeIf { it.isNotEmpty() && '/' !in it && it != place.name }, far).joinToString(" · "), 14f, looks.faint))
        val written = place.street.takeIf { it.isNotEmpty() }?.let { detail(it, looks.text) {} }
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
        if (streetViewLikely(place.lat, place.lon)) detail(t("Street view · Google ↗", "Reba umuhanda · Google ↗"), looks.accent) {
            openLink(context, streetViewUrl(place.lat, place.lon))
        }
        if (place.website.startsWith("http")) detail(t("Website", "Urubuga") + " ↗", looks.accent) { open(Intent(Intent.ACTION_VIEW, Uri.parse(place.website))) }
        // A second row of things to do with the place, under keeping it: all in sight, none to be slid to.
        val actions = LinearLayout(context)
        val naming = LinearLayout(context)
        view.addView(saveRow(place) { naming(naming, place, from) }, after(10))
        // At a stop the numbers are what one came for: above the address, however long that runs.
        if (place.kind == "bus_stop") buses(place)
        AddressCard(context, looks).add(body, actions, place, written) { spot == place }
        view.addView(actions, after(6))
        view.addView(naming)
        view.addView(howToFind(place, from))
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

    /** A picture, when there is a free one of this very place, above what is written about it. */
    private fun photo(place: Spot) {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        body.addView(box)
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

    private fun detail(words: String, color: Int, tap: () -> Unit) = text(words, 14f, color).apply {
        setOnClickListener { tap() }
        body.addView(this, after(6))
    }

    private fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }

    /** The numbers that call at this stop; tapping one draws the rest of its way. */
    private fun buses(place: Spot) {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        body.addView(box, after(10))
        thread {
            val legs = runCatching { MapStore.bus(context)?.calling(place.lat, place.lon) }.getOrNull().orEmpty()
            view.post {
                if (spot != place) return@post
                if (legs.isEmpty()) return@post box.addView(text(t("No bus numbers on the map for this stop.", "Nta nimero za bisi kuri iki cyapa."), 13f, looks.faint))
                val numbers = LinearLayout(context)
                legs.forEach { leg ->
                    numbers.addView(button(leg.number) {
                        thread {
                            val way = followed(runCatching { MapStore.router(context) }.getOrNull(), leg.stops)
                            view.post { if (spot == place) ride(leg, way) }
                        }
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(6) })
                }
                box.addView(HorizontalScrollView(context).apply { addView(numbers) })
            }
        }
    }

    private fun share(place: Spot) {
        thread {
            // What a driver can act on without the app: the address, the landmark, then a link to the spot.
            val street = runCatching { MapStore.router(context)?.streetAt(place.lat, place.lon) }.getOrNull().orEmpty()
            val area = Areas.at(context, place.lat, place.lon)?.first?.let(::address).orEmpty()
            val words = sharedPlace(place.name, Address.line(context, place), street, area, nearWords(context, place.lat, place.lon), spotLink(place.lat, place.lon), FindIt.at(context, place.lat, place.lon))
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)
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

    /** The words for the last metres, above the buttons so that whoever is going there sees them. */
    private fun howToFind(place: Spot, from: Pair<Double, Double>?): TextView {
        val words = FindIt.at(context, place.lat, place.lon)
        val said = if (words.isEmpty()) t("✎ Add how to find it (gate, landmark)", "✎ Andika uko wahagera (urugi, ikimenyetso)") else findLine(words) + "  ✎"
        return text(said, 14f, if (words.isEmpty()) looks.accent else looks.text).apply {
            setPadding(0, looks.dp(10), 0, looks.dp(2))
            maxLines = 3
            setOnClickListener { FindIt.ask(context, place.lat, place.lon) { if (spot == place) show(place, from) } }
        }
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
                val chip = looks.pill("", 13f, looks.soft, if (chosen) looks.accent else looks.text)
                chip.text = Art.lead(context, SavedPlaces.art(tag), words, 16)
                chip.elevation = 0f
                chip.minHeight = looks.dp(40)
                chip.gravity = Gravity.CENTER
                chip.setOnClickListener { SavedPlaces.toggle(context, tag, place); fill() }
                row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = looks.dp(6) })
            }
        }
        fill()
        return row
    }
}
