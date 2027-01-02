package rw.itunda.maps

import android.content.Context
import android.database.sqlite.SQLiteDatabase

/**
 * An address the way it is filled in on a Rwandan form: province, district, sector, cell, village. Someone who
 * knows where a person lives, and no street or spelling for it, gets there by choosing one after another.
 */
internal object AddressBrowse {
    val PROVINCES: List<Pair<Pair<String, String>, List<String>>> = listOf(
        ("Kigali City" to "Umujyi wa Kigali") to listOf("Gasabo", "Kicukiro", "Nyarugenge"),
        ("Northern Province" to "Intara y'Amajyaruguru") to listOf("Burera", "Gakenke", "Gicumbi", "Musanze", "Rulindo"),
        ("Southern Province" to "Intara y'Amajyepfo") to listOf("Gisagara", "Huye", "Kamonyi", "Muhanga", "Nyamagabe", "Nyanza", "Nyaruguru", "Ruhango"),
        ("Eastern Province" to "Intara y'Iburasirazuba") to listOf("Bugesera", "Gatsibo", "Kayonza", "Kirehe", "Ngoma", "Nyagatare", "Rwamagana"),
        ("Western Province" to "Intara y'Iburengerazuba") to listOf("Karongi", "Ngororero", "Nyabihu", "Nyamasheke", "Rubavu", "Rusizi", "Rutsiro"),
    )

    /** What is chosen at each step. */
    fun step(chosen: Int): String = when (chosen) {
        0 -> t("Choose a province", "Hitamo intara")
        1 -> t("Choose a district", "Hitamo akarere")
        2 -> t("Choose a sector", "Hitamo umurenge")
        3 -> t("Choose a cell", "Hitamo akagari")
        else -> t("Choose a village", "Hitamo umudugudu")
    }

    private val COLUMNS = listOf("district", "sector", "cell", "village")

    private fun <T> open(context: Context, use: (SQLiteDatabase) -> T): T? = runCatching {
        SQLiteDatabase.openDatabase(MapStore.areas(context).path, null, SQLiteDatabase.OPEN_READONLY).use(use)
    }.getOrNull()

    /** The choices under [path]: the province's name, then district, sector and cell as far as chosen. */
    fun under(context: Context, path: List<String>): List<String> {
        if (path.isEmpty()) return PROVINCES.map { t(it.first.first, it.first.second) }
        if (path.size == 1) return PROVINCES.firstOrNull { t(it.first.first, it.first.second) == path[0] }?.second.orEmpty()
        val known = path.drop(1)
        val column = COLUMNS[known.size]
        val where = known.indices.joinToString("") { " AND ${COLUMNS[it]} = ?" }.replace("village = ?", "name = ?")
        val select = if (column == "village") "name" else column
        return open(context) { db ->
            db.rawQuery("SELECT DISTINCT $select FROM area WHERE level = 'village'$where ORDER BY $select", known.toTypedArray()).use { c ->
                generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
            }
        }.orEmpty()
    }

    /** The village at the end of the path, as a place to show. */
    fun village(context: Context, path: List<String>, name: String): Spot? = open(context) { db ->
        db.rawQuery(
            "SELECT shape FROM area WHERE level = 'village' AND district = ? AND sector = ? AND cell = ? AND name = ?",
            arrayOf(path[1], path[2], path[3], name),
        ).use { c ->
            if (!c.moveToNext()) return@use null
            val (lat, lon) = within(Areas.rings(c.getBlob(0))) ?: return@use null
            Spot(name, "", "umudugudu", lat, lon, street = address(Area(name, path[3], path[2], path[1])))
        }
    }

    /**
     * A point that is really inside a shape: the middle of its box where that is, and for a bent village, whose
     * middle is its neighbour's, the middle of the widest stretch across it at that height.
     */
    fun within(outline: Outline): Pair<Double, Double>? {
        val lats = outline.flatMap { ring -> (ring.indices step 2).map { ring[it] } }
        val lons = outline.flatMap { ring -> (1 until ring.size step 2).map { ring[it] } }
        if (lats.isEmpty()) return null
        val lat = (lats.min() + lats.max()) / 2
        val lon = (lons.min() + lons.max()) / 2
        if (Areas.inside(lat, lon, outline)) return lat to lon
        val crossed = outline.flatMap { ring ->
            (ring.indices step 2).mapNotNull { i ->
                val j = if (i == 0) ring.size - 2 else i - 2
                if ((ring[i] > lat) == (ring[j] > lat)) null
                else (ring[j + 1] - ring[i + 1]) * (lat - ring[i]) / (ring[j] - ring[i]) + ring[i + 1]
            }
        }.sorted()
        val widest = crossed.chunked(2).filter { it.size == 2 }.maxByOrNull { it[1] - it[0] } ?: return null
        return lat to (widest[0] + widest[1]) / 2
    }
}
