package rw.itunda.maps

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Names the bus line drawn on the map, small enough to leave the line in sight. A tap on the name goes back to
 * its stops; ✕ takes the line off. It leaves by itself as soon as the map is drawing something else.
 */
internal class LineBanner(context: Context, looks: MapLooks, root: FrameLayout, private val remove: () -> Unit) {
    private var points: DoubleArray? = null
    private var again: () -> Unit = {}
    private val name = TextView(context).apply {
        textSize = 15f
        setTextColor(looks.text)
        setPadding(looks.dp(18), looks.dp(14), looks.dp(8), looks.dp(14))
        setOnClickListener { again() }
    }
    private val view = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = looks.rounded(looks.card, 18)
        elevation = looks.dp(3).toFloat()
        visibility = View.GONE
        isClickable = true
    }

    init {
        view.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
        view.addView(TextView(context).apply {
            text = "✕"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(looks.text)
            contentDescription = t("Remove the line", "Kuraho inzira")
            setOnClickListener { remove() }
        }, LinearLayout.LayoutParams(looks.dp(48), looks.dp(48)))
        root.addView(view, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { // Room is left on the right for the map's own buttons.
            setMargins(looks.dp(8), 0, looks.dp(72), looks.dp(Tabs.BAR + 8)) })
    }

    val shown get() = view.visibility == View.VISIBLE

    fun show(words: String, way: DoubleArray, back: () -> Unit) {
        points = way
        again = back
        name.text = words
        view.visibility = View.VISIBLE
    }

    /** What the map is drawing now: anything but this line's way, and the name no longer belongs. */
    fun drawing(now: DoubleArray?) {
        if (now !== points) view.visibility = View.GONE
    }
}
