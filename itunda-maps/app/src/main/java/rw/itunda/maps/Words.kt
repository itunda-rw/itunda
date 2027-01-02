package rw.itunda.maps

import android.content.Context
import kotlin.math.roundToInt

/** English or Kinyarwanda, as chosen on the map. */
object Lang {
    var rw = false
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("map", Context.MODE_PRIVATE)

    fun load(context: Context) {
        rw = prefs(context).getBoolean("rw", context.resources.configuration.locales[0].language == "rw")
    }

    fun swap(context: Context) {
        rw = !rw
        prefs(context).edit().putBoolean("rw", rw).apply()
    }
}

fun t(english: String, kinyarwanda: String) = if (Lang.rw) kinyarwanda else english

/** Words that stand on their own begin with a capital. */
fun String.sentence(): String = replaceFirstChar { it.uppercase() }

fun distance(meters: Double): String = if (meters < 1000) "${meters.toInt()} m" else "%.1f km".format(meters / 1000)

fun duration(seconds: Double): String {
    val minutes = (seconds / 60).roundToInt().coerceAtLeast(1)
    val hours = minutes / 60
    return when {
        hours == 0 -> t("$minutes min", "iminota $minutes")
        minutes % 60 == 0 -> t("$hours h", "amasaha $hours")
        else -> t("$hours h ${minutes % 60} min", "amasaha $hours n'iminota ${minutes % 60}")
    }
}

/** What a kind of place is called; empty when there is nothing useful to say. */
fun kindName(kind: String): String = when (kind) {
    "pin" -> t("Dropped pin", "Aho wahisemo")
    "city", "town" -> t("Town", "Umujyi")
    "suburb", "neighbourhood", "quarter", "village", "hamlet" -> t("Area", "Agace")
    "street" -> t("Street", "Umuhanda")
    "province" -> t("Province", "Intara")
    "district" -> t("District", "Akarere")
    "sector" -> t("Sector", "Umurenge")
    "cell" -> t("Cell", "Akagari")
    "umudugudu" -> t("Village", "Umudugudu")
    "cafe" -> t("Café", "Kafe")
    "restaurant", "fast_food" -> t("Restaurant", "Resitora")
    "supermarket", "convenience", "mall", "department_store" -> t("Shop", "Iduka")
    "marketplace" -> t("Market", "Isoko")
    "plot" -> t("Registered plot", "Ikibanza")
    "trading_centre" -> t("Trading centre", "Santere y'ubucuruzi")
    "aerodrome" -> t("Airport", "Ikibuga cy'indege")
    "pharmacy" -> t("Pharmacy", "Farumasi")
    "hospital" -> t("Hospital", "Ibitaro")
    "clinic", "doctors", "dentist" -> t("Clinic", "Ivuriro")
    "bank", "atm" -> t("Bank / ATM", "Banki / ATM")
    "money_transfer" -> t("Money agent", "Umu ajenti w'amafaranga")
    "fuel" -> t("Fuel station", "Sitasiyo ya lisansi")
    "bus_stop" -> t("Bus stop", "Icyapa cya bisi")
    "motorcycle_taxi" -> t("Moto stand", "Aho abamotari bahagarara")
    "school", "university", "college" -> t("School", "Ishuri")
    "place_of_worship" -> t("Place of worship", "Urusengero")
    "stadium", "sports_centre", "pitch" -> t("Sports", "Imikino")
    "industrial" -> t("Industrial park", "Icyanya cy'inganda")
    "hotel", "guest_house" -> t("Hotel", "Hoteli")
    else -> ""
}

/** "Village, Cell, Sector, District", as people here give an address. */
fun address(area: Area): String = listOf(
    t("${area.village} village", "Umudugudu wa ${area.village}"),
    t("${area.cell} cell", "Akagari ka ${area.cell}"),
    t("${area.sector} sector", "Umurenge wa ${area.sector}"),
    t("${area.district} district", "Akarere ka ${area.district}"),
).joinToString(", ")

/** When one would leave now and get there, on Rwanda's clock: "14:05–14:17". */
fun clock(seconds: Double): String {
    val format = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("Africa/Kigali") }
    val now = System.currentTimeMillis()
    return format.format(now) + "–" + format.format(now + (seconds * 1000).toLong())
}
