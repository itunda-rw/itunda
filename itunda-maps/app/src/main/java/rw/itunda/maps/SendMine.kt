package rw.itunda.maps

import android.view.View
import android.widget.LinearLayout

/**
 * "Send where I am": offered for a little while above the buttons after the map has gone to where one is. A moto
 * rider or a friend is then sent the landmark, house code and link for that very spot.
 */
internal class SendMine(looks: MapLooks, private val tap: (Double, Double) -> Unit) {
    private var at = 0.0 to 0.0
    val view = looks.pill(t("Send where I am", "Ohereza aho ndi"), 14f, looks.card, looks.accent)
    private val away = Runnable { view.visibility = View.GONE }

    init {
        view.visibility = View.GONE
        view.layoutParams = LinearLayout.LayoutParams(-2, -2)
        view.setOnClickListener { away.run(); tap(at.first, at.second) }
    }

    /** [within] is how far off the phone says this may be, in metres; null when it does not say. */
    fun offer(lat: Double, lon: Double, within: Float?) {
        at = lat to lon
        val rough = within != null && within > SHARP
        view.text = t("Send where I am", "Ohereza aho ndi") + when {
            within == null -> ""
            rough -> t(" · rough, ±${within.toInt()} m", " · ugereranyije, ±${within.toInt()} m")
            else -> " · ±${within.toInt()} m"
        }
        view.visibility = View.VISIBLE
        view.removeCallbacks(away)
        view.postDelayed(away, 15_000)
    }
}
