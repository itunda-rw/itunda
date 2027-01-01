package rw.itunda.maps

import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView

/** What the directions screen offers before a destination is chosen: home, work and the last journeys. */
internal fun starts(context: Context, looks: MapLooks, mine: String, go: (RecentRoutes.Route) -> Unit, again: () -> Unit): LinearLayout {
    val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun row(art: String, words: String, color: Int, tap: () -> Unit) = rows.addView(
        TextView(context).apply {
            text = Art.lead(context, art, words)
            textSize = 15f
            maxLines = 2
            setTextColor(color)
            setPadding(looks.dp(4), looks.dp(11), looks.dp(4), looks.dp(11))
            setOnClickListener { tap() }
        },
    )
    SavedPlaces.all(context).filter { it.tag != SavedPlaces.STAR }.forEach { (tag, spot) ->
        val label = if (tag == SavedPlaces.HOME) t("Home", "Mu rugo") else t("Work", "Ku kazi")
        row(SavedPlaces.art(tag), "$label  ·  ${spot.name}", looks.text) { go(RecentRoutes.Route(null, spot, "")) }
    }
    val past = RecentRoutes.all(context)
    past.forEach { route -> row("clock", "${route.from?.name ?: mine} → ${route.to.name}", looks.text) { go(route) } }
    if (past.isNotEmpty()) row("clock", t("Clear recent routes", "Siba inzira waherutse"), looks.faint) { RecentRoutes.forget(context); again() }
    return rows
}
