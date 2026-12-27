package rw.itunda.iris.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Read-only access to the user's Android calendars.
 * Call only after the user asks for calendar information and grants READ_CALENDAR.
 * Iris never creates, edits, or deletes calendar entries through this reader.
 */
internal class CalendarAgendaReader(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun today(): CalendarAgenda {
        check(hasPermission()) { "Calendar permission is not granted." }

        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val beginMillis = start.timeInMillis
        val endMillis = end.timeInMillis

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(beginMillis.toString())
            .appendPath(endMillis.toString())
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY,
        )

        val events = mutableListOf<CalendarAgendaEvent>()
        context.contentResolver.query(
            uri,
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            val titleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
            val beginIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
            val endIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
            val locationIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_LOCATION)
            val allDayIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)

            while (cursor.moveToNext()) {
                events += CalendarAgendaEvent(
                    title = cursor.getString(titleIndex)?.take(160)?.ifBlank { "Untitled event" } ?: "Untitled event",
                    beginMillis = cursor.getLong(beginIndex),
                    endMillis = cursor.getLong(endIndex),
                    location = cursor.getString(locationIndex)?.take(160)?.takeIf { it.isNotBlank() },
                    allDay = cursor.getInt(allDayIndex) == 1,
                )
            }
        }

        val date = DateFormat.getDateInstance(DateFormat.FULL, Locale.getDefault()).format(Date(beginMillis))
        return CalendarAgenda(date = date, events = events)
    }
}

internal data class CalendarAgenda(
    val date: String,
    val events: List<CalendarAgendaEvent>,
) {
    fun asPlainLanguage(): String = buildString {
        append("Your schedule for ")
        append(date)
        append(".\n")
        if (events.isEmpty()) {
            append("You have no calendar events today.")
        } else {
            append("You have ${events.size} ")
            append(if (events.size == 1) "event" else "events")
            append(" today.\n")
            events.forEachIndexed { index, event ->
                append(index + 1)
                append(". ")
                if (event.allDay) append("All day")
                else {
                    append(DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(event.beginMillis)))
                    append("–")
                    append(DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(event.endMillis)))
                }
                append(": ")
                append(event.title)
                event.location?.let { append(" ("); append(it); append(")") }
                if (index != events.lastIndex) append('\n')
            }
        }
    }
}

internal data class CalendarAgendaEvent(
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val location: String?,
    val allDay: Boolean,
)
