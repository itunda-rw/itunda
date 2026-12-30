package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.TextView

/** The colours of the buttons and cards that float on the map, light or dark to match it. */
class MapLooks(private val context: Context, val dark: Boolean) {
    val card = if (dark) 0xFF201E2E.toInt() else 0xFFFFFFFF.toInt()
    val text = if (dark) 0xFFF9F8FF.toInt() else 0xFF1F1D29.toInt()
    val faint = if (dark) 0xFFA5A1BD.toInt() else 0xFF6F6C7A.toInt()
    val soft = if (dark) 0xFF2E2B42.toInt() else 0xFFF0EEF7.toInt()
    val accent = 0xFF8B7CF6.toInt()
    val onAccent = 0xFF1B1730.toInt()

    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radius: Int = 18) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color) }

    /** A tappable piece of text on a rounded card that casts a shadow. */
    fun pill(words: String, size: Float = 14f, fill: Int = card, ink: Int = text) = TextView(context).apply {
        this.text = words
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(ink)
        setPadding(dp(14), dp(9), dp(14), dp(9))
        background = rounded(fill)
        elevation = dp(3).toFloat()
    }

    /** A small mark for one of many places. */
    fun dot(): Bitmap {
        val side = dp(16)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        canvas.drawCircle(side / 2f, side / 2f, side / 2f, paint)
        paint.color = accent
        canvas.drawCircle(side / 2f, side / 2f, side * 0.34f, paint)
        return bitmap
    }

    /** A map pin in his colour, drawn here so that no picture has to be shipped. */
    fun pin(): Bitmap {
        val w = dp(30).toFloat()
        val h = dp(40).toFloat()
        val bitmap = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        val drop = Path().apply {
            moveTo(w / 2, h)
            cubicTo(w * 0.05f, h * 0.55f, 0f, h * 0.45f, 0f, w / 2)
            arcTo(0f, 0f, w, w, 180f, 180f, false)
            cubicTo(w, h * 0.45f, w * 0.95f, h * 0.55f, w / 2, h)
            close()
        }
        canvas.drawPath(drop, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(w / 2, w / 2, w * 0.18f, paint)
        return bitmap
    }
}

/** What a kind of place from the map data is called. */
fun kindName(kind: String): String = when (kind) {
    "pin" -> "선택한 위치"
    "cafe" -> "카페"
    "restaurant" -> "음식점"
    "fast_food" -> "패스트푸드"
    "bakery" -> "빵집"
    "convenience" -> "편의점"
    "supermarket" -> "마트"
    "mall", "department_store" -> "쇼핑몰"
    "pharmacy" -> "약국"
    "hospital" -> "병원"
    "clinic", "doctors" -> "의원"
    "dentist" -> "치과"
    "bank" -> "은행"
    "atm" -> "ATM"
    "school" -> "학교"
    "university" -> "대학교"
    "library" -> "도서관"
    "police" -> "경찰서"
    "post_office" -> "우체국"
    "cinema" -> "영화관"
    "theatre" -> "공연장"
    "attraction" -> "명소"
    "museum" -> "박물관"
    "hotel" -> "호텔"
    "park" -> "공원"
    "station" -> "역"
    "bus_stop" -> "버스정류장"
    else -> ""
}
