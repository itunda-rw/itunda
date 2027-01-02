package rw.itunda.maps

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** More rows than this are not read; a town's name narrows them down. */
private const val ROWS = 120

/** Every bus fare between towns that RURA sets, looked up by town: "huye", or "musanze rubavu". */
internal class FareScreen(private val context: Context, asked: String = "") {
    private val looks = MapLooks(context, context.getSharedPreferences("map", Context.MODE_PRIVATE).getBoolean("dark", false))
    private val dialog = Dialog(context, if (looks.dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
    private val rows = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(24), looks.dp(4), looks.dp(24), looks.dp(24))
    }
    /** For the tests: the lines now listed. */
    internal var listed: List<FareLine> = emptyList()
        private set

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
        val head = words(t("Bus fares between towns", "Ibiciro bya bisi hagati y'imijyi"), 24f).apply { typeface = Typeface.DEFAULT_BOLD }
        root.addView(head, wide(0))
        root.addView(words(t("Set by RURA, from 6 April 2026.", "Byashyizweho na RURA, kuva ku wa 6 Mata 2026."), 14f, looks.faint), wide(6))
        val box = EditText(context).apply {
            hint = t("Town, or two towns", "Umujyi, cyangwa imijyi ibiri")
            isSingleLine = true
            textSize = 17f
            setTextColor(looks.text)
            setHintTextColor(looks.faint)
            background = looks.rounded(looks.soft, 14)
            setPadding(looks.dp(16), looks.dp(14), looks.dp(16), looks.dp(14))
            setText(asked)
        }
        root.addView(box, wide(14))
        root.addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, 0, 1f))
        box.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(text: Editable) = list(text.toString())
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        dialog.setContentView(root)
        dialog.window?.let {
            it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            @Suppress("DEPRECATION") // Before Android 11 this is how the keyboard gets its room.
            it.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            keepClearOfBars(it, root, looks.card, !looks.dark)
        }
        list(asked)
    }

    private fun words(said: String, size: Float, color: Int = looks.text) = TextView(context).apply {
        text = said
        textSize = size
        setTextColor(color)
    }

    private fun wide(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { setMargins(looks.dp(24), looks.dp(top), looks.dp(24), 0) }

    private fun list(asked: String) {
        listed = matching(OfficialFares.load(context), asked)
        rows.removeAllViews()
        if (listed.isEmpty()) {
            rows.addView(words(t("RURA has no line by that name. Try the nearest town.", "Nta rugendo rwa RURA rufite iryo zina. Gerageza umujyi uri hafi."), 15f, looks.faint).apply { setPadding(0, looks.dp(14), 0, 0) })
        }
        listed.take(ROWS).forEach { line ->
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, looks.dp(13), 0, looks.dp(13))
            }
            val via = if (line.via.isEmpty()) "" else "\n" + t("via ${line.via}", "unyuze ${line.via}")
            row.addView(words("${line.from} → ${line.to}$via", 15f), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(words("RWF ${line.fare}", 16f).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = looks.dp(12) })
            rows.addView(row)
        }
        if (listed.size > ROWS) {
            rows.addView(words(t("${listed.size - ROWS} more: type a town.", "Izindi ${listed.size - ROWS}: andika umujyi."), 14f, looks.faint))
        }
    }

    fun show() = dialog.show()
    fun close() = dialog.dismiss()

    companion object {
        /**
         * The lines that touch what is typed, each turned so that the first town typed is where it starts, in
         * order of where they go. With nothing typed, the lines out of Kigali.
         */
        fun matching(lines: List<FareLine>, asked: String): List<FareLine> {
            val words = asked.lowercase().split(' ', ',', '-', '>', '→').filter { it.isNotEmpty() }.ifEmpty { listOf("nyabugogo") }
            // "Kigali" is what people call the start of every line out of Nyabugogo.
            val typed = words.map { if (it == "kigali") "nyabugogo" else it }
            fun has(name: String, word: String) = name.lowercase().split(' ', '-', '(', ')').any { it.startsWith(word) }
            return lines.filter { line -> typed.all { has(line.from, it) || has(line.to, it) || has(line.via, it) } }
                .map { if (!has(it.from, typed[0]) && has(it.to, typed[0])) it.reversed() else it }
                .sortedWith(compareBy({ it.from }, { it.to }, { it.fare }))
        }
    }
}
