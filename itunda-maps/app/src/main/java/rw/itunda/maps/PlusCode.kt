package rw.itunda.maps

/** Plus Codes (Open Location Code): a house with no number still has one, to about three metres, with no internet. */
object PlusCode {
    private const val DIGITS = "23456789CFGHJMPQRVWX"
    // Steps in one degree once all eleven digits are used.
    private const val ALONG_LAT = 40_000L
    private const val ALONG_LON = 32_000L

    fun of(lat: Double, lon: Double): String {
        var y = ((lat + 90) * ALONG_LAT).toLong().coerceIn(0, 180 * ALONG_LAT - 1)
        var x = (((lon + 180).mod(360.0)) * ALONG_LON).toLong()
        val code = StringBuilder()
        // The last digit picks one of 5 rows by 4 columns; the five pairs before it are base twenty.
        code.append(DIGITS[((y % 5) * 4 + x % 4).toInt()])
        y /= 5
        x /= 4
        repeat(5) {
            code.insert(0, "${DIGITS[(y % 20).toInt()]}${DIGITS[(x % 20).toInt()]}")
            y /= 20
            x /= 20
        }
        return code.insert(8, '+').toString()
    }

    /** The middle of the square a full code of ten or eleven digits stands for; null for anything else. */
    fun read(text: String): Pair<Double, Double>? {
        val code = text.trim().uppercase()
        if (!Regex("[$DIGITS]{8}\\+[$DIGITS]{2,3}").matches(code)) return null
        val digits = code.replace("+", "")
        var y = 0L
        var x = 0L
        for (pair in 0 until 5) {
            y = y * 20 + DIGITS.indexOf(digits[pair * 2])
            x = x * 20 + DIGITS.indexOf(digits[pair * 2 + 1])
        }
        val fine = digits.getOrNull(10)?.let { DIGITS.indexOf(it) }
        val lat = (y * 5 + (fine?.div(4) ?: 2) + if (fine == null) 0.0 else 0.5) / ALONG_LAT - 90
        val lon = (x * 4 + (fine?.rem(4) ?: 2) + if (fine == null) 0.0 else 0.5) / ALONG_LON - 180
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }
}

/** "-1.9500, 30.0590" as typed or pasted, if it is somewhere in or near Rwanda. */
fun coordinates(text: String): Pair<Double, Double>? {
    val (lat, lon) = Regex("\\s*(-?\\d{1,2}\\.\\d+)\\s*[, ]\\s*(\\d{1,3}\\.\\d+)\\s*").matchEntire(text)?.destructured ?: return null
    return (lat.toDouble() to lon.toDouble()).takeIf { it.first in -3.0..-1.0 && it.second in 28.8..31.0 }
}
