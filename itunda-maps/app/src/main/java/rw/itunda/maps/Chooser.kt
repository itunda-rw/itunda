package rw.itunda.maps

import android.app.Activity
import android.graphics.PointF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/**
 * Picking a spot by sliding the map under a pin that stays in the middle, which is far easier to get exactly right
 * than holding a finger on a house. The address under the pin is read as the map comes to rest.
 */
class Chooser(
    private val activity: Activity,
    private val looks: MapLooks,
    root: FrameLayout,
    private val map: () -> MapLibreMap?,
    private val showing: (Boolean) -> Unit,
) {
    private val pin = ImageView(activity).apply { setImageBitmap(looks.pin()); visibility = View.GONE }
    private val words = TextView(activity).apply { textSize = 15f; setTextColor(looks.text); minLines = 2 }
    private val card = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(20), looks.dp(16), looks.dp(20), looks.dp(16))
        background = looks.rounded(looks.card, 24)
        elevation = looks.dp(8).toFloat()
        isClickable = true
        visibility = View.GONE
    }
    private var chosen: (Spot) -> Unit = {}
    private var address = ""
    private val rest = MapLibreMap.OnCameraIdleListener { read() }

    val shown get() = card.visibility == View.VISIBLE

    /**
     * The point under the pin's tip, read off the screen. Not the camera's target: after a way or an area has been
     * fitted between panels, the camera keeps that padding and its target is no longer in the middle.
     */
    internal fun under(): LatLng? = map()?.let { it.projection.fromScreenLocation(PointF(it.width / 2f, it.height / 2f)) }

    /** For the tests: what is written under the pin. */
    internal val says get() = words.text.toString()

    init {
        root.addView(pin, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        card.addView(words)
        val buttons = LinearLayout(activity)
        fun button(label: String, main: Boolean, tap: () -> Unit) = buttons.addView(
            looks.pill(label, 16f, if (main) looks.accent else looks.soft, if (main) looks.onAccent else looks.text).apply {
                elevation = 0f
                minHeight = looks.dp(48)
                setOnClickListener { tap() }
            },
            LinearLayout.LayoutParams(0, -2, if (main) 2f else 1f).apply { marginEnd = looks.dp(6) },
        )
        button(t("Cancel", "Reka"), false, ::close)
        button(t("Choose this spot", "Hitamo aha"), true, ::choose)
        card.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(12) })
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(looks.dp(8), 0, looks.dp(8), looks.dp(8)) })
    }

    fun open(picked: (Spot) -> Unit) {
        chosen = picked
        showing(true)
        pin.visibility = View.VISIBLE
        card.visibility = View.VISIBLE
        map()?.addOnCameraIdleListener(rest)
        read()
    }

    fun close() {
        map()?.removeOnCameraIdleListener(rest)
        pin.visibility = View.GONE
        card.visibility = View.GONE
        showing(false)
    }

    internal fun choose() {
        val at = under() ?: return
        val name = address.split(", ").take(2).joinToString(", ").ifEmpty { t("Dropped pin", "Aho wahisemo") }
        close()
        chosen(Spot(name, "", "pin", at.latitude, at.longitude, street = address))
    }

    private fun read() {
        val at = under() ?: return
        address = ""
        words.text = t("Slide the map to put the pin on the door.", "Imura ikarita ushyire akamenyetso ku muryango.")
        thread {
            val found = fullAddress(activity.applicationContext, at.latitude, at.longitude)
            val number = Address.line(activity.applicationContext, Spot("", "", "pin", at.latitude, at.longitude))
            words.post {
                if (!shown || under() != at) return@post
                address = found
                words.text = (found.ifEmpty { t("Slide the map to put the pin on the door.", "Imura ikarita.") }) +
                    number?.let { "\n$it" }.orEmpty()
            }
        }
    }
}
