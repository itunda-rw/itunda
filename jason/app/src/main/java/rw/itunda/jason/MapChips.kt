package rw.itunda.jason

import android.content.Context
import android.view.View
import android.widget.LinearLayout

private val EVERYDAY = listOf(
    Triple("coffee", "카페", setOf("cafe")),
    Triple("restaurant", "음식점", setOf("restaurant", "fast_food")),
    Triple("market", "편의점", setOf("convenience")),
    Triple("transit", "지하철역", setOf("station")),
)

private val MORE = listOf(
    Triple("face-mask", "약국", setOf("pharmacy", "chemist")),
    Triple("face-thermometer", "병원", setOf("hospital", "clinic", "doctors")),
    Triple("bank", "ATM", setOf("atm", "bank")),
)

/** The row under the search box: directions and the everyday places, with the rest behind "⋯". */
fun mapChips(context: Context, looks: MapLooks, route: () -> Unit, around: (Set<String>) -> Unit, switchColours: () -> Unit): LinearLayout {
    val row = LinearLayout(context).apply { setPadding(looks.dp(2), looks.dp(8), looks.dp(2), looks.dp(6)) }
    fun chip(words: CharSequence, main: Boolean = false, tap: () -> Unit) =
        looks.pill("", 14f, if (main) looks.accent else looks.card, if (main) looks.onAccent else looks.text).apply {
            text = words
            elevation = looks.dp(2).toFloat()
            setOnClickListener { tap() }
            row.addView(this, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = looks.dp(8) })
        }
    chip(Art.lead(context, "line-compass", "길찾기"), main = true, tap = route)
    EVERYDAY.forEach { (art, words, kinds) -> chip(Art.lead(context, art, words, 17)) { around(kinds) } }
    val hidden = MORE.map { (art, words, kinds) -> chip(Art.lead(context, art, words, 17)) { around(kinds) } } +
        chip("실시간 키") { liveKeys(context) } +
        chip(if (looks.dark) "밝은 지도" else "어두운 지도", tap = switchColours)
    hidden.forEach { it.visibility = View.GONE }
    lateinit var more: View
    more = chip("⋯") {
        hidden.forEach { it.visibility = View.VISIBLE }
        more.visibility = View.GONE
    }
    // "⋯" sits after the everyday ones, ahead of what it reveals.
    row.removeView(more)
    row.addView(more, 1 + EVERYDAY.size)
    return row
}
