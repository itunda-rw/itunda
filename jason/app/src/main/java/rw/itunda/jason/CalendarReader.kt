package rw.itunda.jason

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

fun Context.canReadCalendar() =
    checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/** Events between two local times, earliest first. Empty without calendar permission. */
fun readEvents(context: Context, from: LocalDateTime, to: LocalDateTime): List<Event> {
    if (!context.canReadCalendar()) return emptyList()
    val zone = ZoneId.systemDefault()
    val uri = Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, from.atZone(zone).toInstant().toEpochMilli())
        ContentUris.appendId(it, to.atZone(zone).toInstant().toEpochMilli())
    }.build()
    val columns = arrayOf(Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION, Instances.EVENT_ID, Instances.RRULE)
    val out = mutableListOf<Event>()
    context.contentResolver.query(uri, columns, "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC")?.use { c ->
        while (c.moveToNext() && out.size < 100) {
            val allDay = c.getInt(3) == 1
            // All-day events are stored at UTC midnight.
            fun local(col: Int) = Instant.ofEpochMilli(c.getLong(col)).atZone(if (allDay) ZoneId.of("UTC") else zone).toLocalDateTime()
            out += Event(c.getString(0) ?: "(no title)", local(1), local(2), allDay, c.getString(4), c.getLong(5), !c.getString(6).isNullOrEmpty())
        }
    }
    return out
}
