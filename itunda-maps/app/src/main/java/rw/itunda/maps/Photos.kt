package rw.itunda.maps

import android.content.Context
import android.database.sqlite.SQLiteDatabase

/** A picture of a place from Wikimedia Commons, with who took it and on what terms: both must be shown. */
class Photo(val name: String, val lat: Double, val lon: Double, val author: String, val licence: String, val page: String)

/** A photo belongs to a place when the names agree and they stand this close, in metres. */
private const val SAME_PLACE = 600.0

private fun simple(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

/**
 * Whether [photo] shows the place called [name] at [lat], [lon]. Being near is not enough: a wrong picture on a
 * card misleads more than none. So the names must match, or one must hold the whole of the other.
 */
internal fun shows(photo: Photo, name: String, lat: Double, lon: Double): Boolean {
    val a = simple(photo.name)
    val b = simple(name)
    val alike = a == b || (a.length >= 8 && a in b) || (b.length >= 8 && b in a)
    return a.isNotEmpty() && alike && PlaceSearch.meters(lat, lon, photo.lat, photo.lon) <= SAME_PLACE
}

object Photos {
    private const val COLUMNS = "name, lat, lon, author, licence, page"

    private fun <T> open(context: Context, use: (SQLiteDatabase) -> T): T? = runCatching {
        SQLiteDatabase.openDatabase(MapStore.photos(context).absolutePath, null, SQLiteDatabase.OPEN_READONLY).use(use)
    }.getOrNull()

    fun all(context: Context): List<Photo> = open(context) { db ->
        db.rawQuery("SELECT $COLUMNS FROM photos", null).use { c ->
            generateSequence {
                if (c.moveToNext()) Photo(c.getString(0), c.getDouble(1), c.getDouble(2), c.getString(3), c.getString(4), c.getString(5)) else null
            }.toList()
        }
    }.orEmpty()

    /** The photo for a place and its bytes, or null. Call off the main thread. */
    fun of(context: Context, spot: Spot): Pair<Photo, ByteArray>? {
        val photo = all(context).filter { shows(it, spot.name, spot.lat, spot.lon) }
            .minByOrNull { PlaceSearch.meters(spot.lat, spot.lon, it.lat, it.lon) } ?: return null
        val bytes = open(context) { db ->
            db.rawQuery("SELECT image FROM photos WHERE page = ?", arrayOf(photo.page)).use { if (it.moveToFirst()) it.getBlob(0) else null }
        } ?: return null
        return photo to bytes
    }
}
