package rw.itunda.maps

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import kotlin.concurrent.thread

private const val LIST = "api/v1/system/maps/contributions"

/**
 * Where someone trusted says yes or no to the places people have sent, oldest first. The server decides who is
 * trusted: any other account is told so and shown nothing.
 */
internal class ReviewScreen(private val context: Context, private val see: (Spot) -> Unit) {
    private val looks = MapLooks(context, context.getSharedPreferences("map", Context.MODE_PRIVATE).getBoolean("dark", false))
    private val dialog = Dialog(context, if (looks.dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
    private val main = android.os.Handler(context.mainLooper)
    private val rows = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(24), 0, looks.dp(24), looks.dp(24))
    }

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(looks.card)
        }
        val back = words("←", 24f).apply {
            gravity = Gravity.CENTER
            contentDescription = t("Back", "Subira inyuma")
            setOnClickListener { dialog.dismiss() }
        }
        root.addView(back, LinearLayout.LayoutParams(looks.dp(56), looks.dp(56)))
        val head = words(t("Places waiting", "Ahantu hategereje"), 24f).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(looks.dp(24), 0, looks.dp(24), looks.dp(8))
        }
        root.addView(head)
        root.addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(root)
        dialog.window?.let {
            it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            keepClearOfBars(it, root, looks.card, !looks.dark)
        }
    }

    /** Signs in first when nobody has since the app was opened. */
    fun open() {
        if (Server.token == null) return Contribute.signIn(context, t("Sign in to check places", "Injira usuzume ahantu"), t("Sign in", "Injira")) { open() }
        dialog.show()
        load()
    }

    private fun load() {
        say(t("Loading…", "Birimo gutegurwa…"))
        thread {
            val result = runCatching { Server.call(LIST) }
            main.post {
                result.onFailure { failed(it) }.onSuccess { answer ->
                    val waiting = answer.getJSONArray("contributions")
                    rows.removeAllViews()
                    if (waiting.length() == 0) say(t("Nothing is waiting.", "Nta kintu gitegereje."))
                    for (i in 0 until waiting.length()) show(waiting.getJSONObject(i))
                }
            }
        }
    }

    private fun show(sent: JSONObject) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, looks.dp(14), 0, looks.dp(14))
        }
        fun text(name: String) = if (sent.isNull(name)) "" else sent.optString(name)
        val kind = if (text("kind") == "CORRECTION") t("Correction to ${text("replacesName")}", "Gukosora ${text("replacesName")}") else t("New place", "Ahantu hashya")
        box.addView(words(text("name"), 18f).apply { typeface = Typeface.DEFAULT_BOLD })
        box.addView(words("$kind · ${kindName(text("category")).ifEmpty { text("category") }}", 14f, looks.faint))
        listOf("phone", "openingHours", "website", "note").map(::text).filter { it.isNotEmpty() }.forEach { box.addView(words(it, 15f)) }
        val spot = Spot(text("name"), "", "pin", sent.getDouble("latitude"), sent.getDouble("longitude"))
        val where = looks.pill(t("See on map", "Reba ku ikarita"), 14f, looks.soft, looks.text)
        where.elevation = 0f
        where.setOnClickListener { dialog.dismiss(); see(spot) }
        val choices = LinearLayout(context)
        choices.addView(where)
        choices.addView(decide(box, text("id"), "approve", t("Approve", "Emeza"), looks.accent, looks.onAccent))
        choices.addView(decide(box, text("id"), "reject", t("Reject", "Anga"), looks.soft, looks.text))
        box.addView(choices, LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(8) })
        rows.addView(box)
    }

    /** Neither answer can be taken back from here, so each is asked for twice. */
    private fun decide(box: LinearLayout, id: String, action: String, label: String, fill: Int, ink: Int): TextView {
        val button = looks.pill(label, 14f, fill, ink)
        button.elevation = 0f
        button.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = looks.dp(8) }
        var sure = false
        button.setOnClickListener {
            if (!sure) {
                sure = true
                button.text = t("$label?", "$label?")
                return@setOnClickListener
            }
            button.isEnabled = false
            thread {
                val result = runCatching { Server.call("$LIST/$id/$action", JSONObject()) }
                main.post { result.onSuccess { rows.removeView(box) }.onFailure { failed(it) } }
            }
        }
        return button
    }

    private fun failed(why: Throwable) {
        val status = (why as? Server.Refused)?.status
        if (status == 401) {
            Server.token = null
            dialog.dismiss()
            return open()
        }
        say(
            when (status) {
                403 -> t("This account may not check places.", "Iyi konti ntiyemerewe gusuzuma ahantu.")
                409 -> t("Someone else has already decided this one. Open the list again.", "Undi muntu yamaze kubifataho umwanzuro.")
                else -> t("Could not reach the itunda server for this.", "Seriveri ya itunda ntiboneka.")
            },
        )
        // Whoever was refused may sign in as someone else.
        if (status == 403) Server.token = null
    }

    private fun say(said: String) {
        rows.removeAllViews()
        rows.addView(words(said, 15f, looks.faint).apply { setPadding(0, looks.dp(14), 0, 0) })
    }

    private fun words(said: String, size: Float, color: Int = looks.text) = TextView(context).apply {
        text = said
        textSize = size
        setTextColor(color)
    }
}
