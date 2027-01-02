package rw.itunda.maps

import java.util.Calendar
import java.util.TimeZone

/*
 * The mornings when Rwanda's roads do not work as usual, worked out from the calendar alone.
 * Umuganda: the last Saturday of the month, 08:00 to 11:00, the whole country.
 * Car Free Day: the first and third Sunday, from 07:00, some roads in Kigali. Published end times differ
 * (10:00 or 11:00) and dates are sometimes moved, so the words say "usually" and "late morning".
 */
internal enum class RoadDay { Umuganda, CarFree }

/** What falls on the date of [day]. */
internal fun roadDay(day: Calendar): RoadDay? {
    val date = day[Calendar.DAY_OF_MONTH]
    return when (day[Calendar.DAY_OF_WEEK]) {
        Calendar.SATURDAY -> RoadDay.Umuganda.takeIf { date + 7 > day.getActualMaximum(Calendar.DAY_OF_MONTH) }
        Calendar.SUNDAY -> RoadDay.CarFree.takeIf { (date - 1) / 7 == 0 || (date - 1) / 7 == 2 }
        else -> null
    }
}

/**
 * The warning for someone planning a journey at [now], in Rwanda's time: this morning's until it is over, else
 * tomorrow's. Car Free Day is only said for journeys that touch Kigali.
 */
internal fun roadNotice(now: Calendar, kigali: Boolean): String? {
    fun counts(day: RoadDay?) = day?.takeIf { it == RoadDay.Umuganda || kigali }
    val today = counts(roadDay(now))?.takeIf { now[Calendar.HOUR_OF_DAY] < 11 }
    val day = today ?: counts(roadDay((now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) })) ?: return null
    val on = if (today != null) t("today", "uyu munsi") else t("tomorrow", "ejo")
    return when (day) {
        RoadDay.Umuganda -> t(
            "Umuganda $on, 08:00–11:00: travel is usually restricted. Plan around it.",
            "Umuganda $on, 08:00–11:00: ingendo zirahagarikwa. Bitegure.",
        )
        RoadDay.CarFree -> t(
            "Car Free Day $on: some Kigali roads are usually closed to cars from 07:00 until late morning.",
            "Siporo rusange $on: imihanda imwe ya Kigali ifungwa ku modoka kuva 07:00.",
        )
    }
}

internal fun rwandaNow(): Calendar = Calendar.getInstance(TimeZone.getTimeZone("Africa/Kigali"))
