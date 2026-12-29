package rw.itunda.jason

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

private val SERVICES = listOf(
    Triple("gyeonggi", "경기도 버스 (data.go.kr 인증키)", "https://www.data.go.kr/data/15080346/openapi.do"),
    Triple("seoul", "서울 지하철 (서울 열린데이터광장 인증키)", "https://data.seoul.go.kr/dataList/OA-12764/F/1/datasetView.do"),
)

/** Where the person puts their own keys. They stay on the phone. */
fun liveKeys(context: Context, saved: () -> Unit = {}): AlertDialog {
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (value * density).toInt()
    val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
    fun words(text: String, size: Float = 13f) = TextView(context).apply { this.text = text; textSize = size }
    box.addView(words("버스는 data.go.kr에서 ‘경기도_버스도착정보’와 ‘경기도_정류소 조회’ 둘 다 활용신청해줘. 키는 이 폰에만 저장돼."))
    val fields = SERVICES.map { (name, title, page) ->
        box.addView(words(title, 15f).apply { setPadding(0, dp(14), 0, 0) })
        val field = EditText(context).apply {
            setText(Live.key(context, name))
            hint = "인증키 붙여넣기"
            isSingleLine = true
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        box.addView(field)
        box.addView(words("키 받는 곳 열기 ›").apply {
            setOnClickListener { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) }
            setPadding(0, dp(4), 0, dp(4))
        })
        name to field
    }
    box.addView(words("서울 지하철 서비스는 암호화가 안 돼서, 그 키는 전송 중에 보일 수 있어.").apply { setPadding(0, dp(10), 0, 0) })
    return AlertDialog.Builder(context)
        .setTitle("실시간 도착 키")
        .setView(box)
        .setPositiveButton("저장") { _, _ -> fields.forEach { (name, field) -> Live.keep(context, name, field.text.toString()) }; saved() }
        .setNegativeButton("닫기", null)
        .show()
}

/** The live arrivals on a stop's or station's card, for someone who has put in a key. */
fun liveSection(context: Context, looks: MapLooks, place: Spot): LinearLayout {
    val bus = place.kind == "bus_stop"
    val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun line(text: String, color: Int = looks.faint, size: Float = 13f, tap: (() -> Unit)? = null) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setPadding(0, looks.dp(3), 0, looks.dp(3))
        if (tap != null) setOnClickListener { tap() }
        box.addView(this)
    }
    fun load() {
        box.removeAllViews()
        if (Live.key(context, if (bus) "gyeonggi" else "seoul").isEmpty()) {
            box.visibility = View.GONE // Nobody is asked for a key; ⋯ has the way in for those who have one.
            return
        }
        line("실시간 도착 확인 중…")
        thread {
            val board = if (bus) Live.buses(context, place.name, place.lat, place.lon) else Live.trains(context, place.name)
            box.post {
                box.removeAllViews()
                board.arrivals.take(5).forEach { line("${it.name}   ${it.words}", looks.text, 14f) }
                board.trouble?.let { line(it) }
                line("↻ 새로고침", looks.accent) { load() }
                if (board.trouble == BAD_KEY) line("키 다시 넣기 ›", looks.accent) { liveKeys(context) { load() } }
            }
        }
    }
    load()
    return box
}
