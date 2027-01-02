package rw.itunda.maps

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * A screen to fill in, in the app's own look: a way back, one question as its title, roomy fields, and one button
 * that stays at the bottom, above the keyboard. Used in place of Android's stock pop-up boxes.
 */
internal class FormScreen(private val context: Context, title: String, explain: String, action: String) {
    val looks = MapLooks(context, context.getSharedPreferences("map", Context.MODE_PRIVATE).getBoolean("dark", false))
    private val dialog = Dialog(context, if (looks.dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(looks.dp(24), looks.dp(4), looks.dp(24), looks.dp(24))
    }
    private val problem = words("", 14f, if (looks.dark) 0xFFFF9B9B.toInt() else 0xFFC4313F.toInt())
    private val button = TextView(context).apply {
        text = action
        textSize = 17f
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        minHeight = looks.dp(54)
    }

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(looks.card)
        }
        val back = words("←", 24f, looks.text).apply {
            gravity = Gravity.CENTER
            contentDescription = t("Back", "Subira inyuma")
            setOnClickListener { dialog.dismiss() }
        }
        root.addView(back, LinearLayout.LayoutParams(looks.dp(56), looks.dp(56)))
        content.addView(words(title, 24f, looks.text).apply { typeface = Typeface.DEFAULT_BOLD })
        content.addView(words(explain, 15f, looks.faint), space(8))
        root.addView(ScrollView(context).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        problem.visibility = View.GONE
        root.addView(problem, LinearLayout.LayoutParams(-1, -2).apply { setMargins(looks.dp(24), looks.dp(8), looks.dp(24), 0) })
        root.addView(button, LinearLayout.LayoutParams(-1, -2).apply { setMargins(looks.dp(16), looks.dp(8), looks.dp(16), looks.dp(12)) })
        dialog.setContentView(root)
        dialog.window?.let {
            it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            @Suppress("DEPRECATION") // Before Android 11 this is how the keyboard gets its room.
            it.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            keepClearOfBars(it, root, looks.card, !looks.dark)
        }
        ready(true)
    }

    fun words(said: String, size: Float, color: Int) = TextView(context).apply {
        text = said
        textSize = size
        setTextColor(color)
    }

    fun space(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = looks.dp(top) }

    /** A named field. [into] is where it goes: the screen, or a part of it that opens later. */
    fun field(label: String, hint: String, value: String = "", type: Int = InputType.TYPE_CLASS_TEXT, into: LinearLayout = content): EditText {
        val name = words(label, 13f, looks.faint)
        val field = EditText(context).apply {
            id = View.generateViewId()
            this.hint = hint
            inputType = type
            setText(value)
            textSize = 17f
            setTextColor(looks.text)
            setHintTextColor(looks.faint)
            background = looks.rounded(looks.soft, 14)
            setPadding(looks.dp(16), looks.dp(14), looks.dp(16), looks.dp(14))
        }
        name.labelFor = field.id
        into.addView(name, space(18))
        into.addView(field, space(6))
        return field
    }

    /** The button can be tapped only when there is enough to act on. */
    fun ready(can: Boolean) {
        button.isEnabled = can
        button.background = looks.rounded(if (can) looks.accent else looks.soft, 14)
        button.setTextColor(if (can) looks.onAccent else looks.faint)
    }

    fun need(field: EditText, enough: (String) -> Boolean) {
        ready(enough(field.text.toString()))
        field.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(text: Editable) = ready(enough(text.toString()))
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    /** What went wrong stays on the screen, next to the button that can try again. */
    fun problem(said: String) {
        problem.text = said
        problem.visibility = View.VISIBLE
    }

    fun onAction(act: () -> Unit) = button.setOnClickListener {
        problem.visibility = View.GONE
        act()
    }

    fun show() = dialog.show()
    fun close() = dialog.dismiss()
}

/** Puts its children side by side and starts a new line when one does not fit. */
internal class Wrap(context: Context, private val gap: Int) : ViewGroup(context) {
    override fun onMeasure(width: Int, height: Int) {
        val most = MeasureSpec.getSize(width)
        var x = 0
        var y = 0
        var row = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + child.measuredWidth > most) {
                x = 0
                y += row + gap
                row = 0
            }
            x += child.measuredWidth + gap
            row = maxOf(row, child.measuredHeight)
        }
        setMeasuredDimension(most, y + row)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        var x = 0
        var y = 0
        var row = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (x > 0 && x + child.measuredWidth > right - left) {
                x = 0
                y += row + gap
                row = 0
            }
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
            x += child.measuredWidth + gap
            row = maxOf(row, child.measuredHeight)
        }
    }
}
