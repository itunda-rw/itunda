package rw.itunda.maps

import android.view.View
import android.widget.LinearLayout

/**
 * "Send where I am": offered for a little while above the buttons after the map has gone to where one is. A moto
 * rider or a friend is then sent the landmark, house code and link for that very spot.
 */
internal class SendMine(looks: MapLooks, tap: () -> Unit) {
    val view = looks.pill(t("Send where I am", "Ohereza aho ndi"), 14f, looks.card, looks.accent)
    private val away = Runnable { view.visibility = View.GONE }

    init {
        view.visibility = View.GONE
        view.layoutParams = LinearLayout.LayoutParams(-2, -2)
        view.setOnClickListener { away.run(); tap() }
    }

    fun offer() {
        view.visibility = View.VISIBLE
        view.removeCallbacks(away)
        view.postDelayed(away, 10_000)
    }
}
