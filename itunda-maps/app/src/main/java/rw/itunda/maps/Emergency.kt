package rw.itunda.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** A toll-free number of Rwanda's, as police.gov.rw, gov.rw and rbc.gov.rw list them (read January 2027). */
internal class Hotline(val number: String, val english: String, val rw: String)

internal val HOTLINES = listOf(
    Hotline("112", "Police", "Polisi"),
    Hotline("912", "Ambulance", "Imbangukiragutabara"),
    Hotline("111", "Fire", "Inkongi"),
    Hotline("113", "Road accident", "Impanuka"),
    Hotline("116", "Child help", "Abana"),
    Hotline("3512", "Gender violence", "Ihohoterwa"),
)

/** The numbers, one tap from the dialler. Nothing is called until the person presses call there. */
internal fun emergencyNumbers(context: Context, looks: MapLooks): View = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(0, looks.dp(6), 0, 0)
    addView(TextView(context).apply {
        text = t("Emergency", "Byihutirwa")
        textSize = 13f
        setTextColor(looks.faint)
        setPadding(looks.dp(6), 0, 0, looks.dp(6))
    })
    val all = Wrap(context, looks.dp(8))
    HOTLINES.forEach { line ->
        all.addView(looks.pill("${line.number}  ${t(line.english, line.rw)}", 14f, looks.soft, looks.text).apply {
            elevation = 0f
            gravity = Gravity.CENTER
            setOnClickListener { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${line.number}"))) } }
        })
    }
    addView(all, LinearLayout.LayoutParams(-1, -2))
}
