package rw.itunda.maps

import android.content.Intent

private const val NUMBER = "(-?\\d{1,3}\\.\\d+)"
private const val COMMA = "(?:,|%2C)\\s*"

/** The ways a spot is written in what people send one another, the surest first. */
private val WRITTEN = listOf(
    Regex("[?&]q=$NUMBER$COMMA$NUMBER"),
    Regex("^geo:$NUMBER$COMMA$NUMBER"),
    Regex("mlat=$NUMBER&mlon=$NUMBER"),
    Regex("@$NUMBER$COMMA$NUMBER"),
)
private val CODE = Regex("(?i)(?<![0-9A-Z])[23456789CFGHJMPQRVWX]{8}\\+[23456789CFGHJMPQRVWX]{2,3}(?![0-9A-Z])")
private val PAIR = Regex("$NUMBER\\s*,\\s*$NUMBER")

/**
 * The spot in Rwanda that a message, a map link or a "geo:" address points to: a house code, or coordinates.
 * Read on the phone; a shortened link says nothing without the internet, so it gives null.
 */
fun spotIn(text: String): Pair<Double, Double>? {
    fun inRwanda(lat: Double, lon: Double) = (lat to lon).takeIf { lat in -2.9..-1.0 && lon in 28.8..31.0 }
    CODE.find(text)?.let { found -> PlusCode.read(found.value)?.let { return inRwanda(it.first, it.second) } }
    for (form in WRITTEN + PAIR) {
        val (lat, lon) = form.find(text)?.destructured ?: continue
        inRwanda(lat.toDouble(), lon.toDouble())?.let { return it }
    }
    return null
}

/** What another app handed over: a location to open, or text shared to the map. Null when started as usual. */
fun handedOver(intent: Intent?): String? = when (intent?.action) {
    Intent.ACTION_VIEW -> intent.dataString
    Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
    else -> null
}
