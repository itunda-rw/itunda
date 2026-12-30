package rw.itunda.jason

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

/**
 * A subway or bus journey in full, set out as Korean map apps do: the time and fare, a bar of the legs, then
 * each step with its clock time down a line in the colour of the train.
 */
class TripSheet(
    context: Context,
    private val looks: MapLooks,
    private val to: String,
    private val trips: List<Trip>,
    /** Guidance to the first station; null when the journey does not start where they are. */
    private val walk: (() -> Unit)?,
    private val from: String = "현재 위치",
    first: Int = 0,
    /** The moment the trips were timed from; the tests fix it. */
    private val opened: LocalDateTime = LocalDateTime.now(),
    /** Set for a time they chose, not for now: "leave in N minutes" would mislead. */
    private val planned: Boolean = false,
    private val onMap: () -> Unit = {},
) : Dialog(context, android.R.style.Theme_Material_Light_NoActionBar) {
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val setOff = opened.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val clock = SimpleDateFormat("a h:mm", Locale.KOREAN)
    private val short = SimpleDateFormat("H:mm", Locale.KOREAN)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawable(ColorDrawable(looks.card or 0xFF000000.toInt()))
        window?.statusBarColor = looks.card or 0xFF000000.toInt()
        setContentView(body)
        // Dark icons in the status bar when the page behind them is light.
        @Suppress("DEPRECATION")
        if (!looks.dark) window?.decorView?.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        fill(first)
    }

    private fun at(seconds: Double) = Date(setOff + (seconds * 1000).toLong())

    private fun text(words: String, size: Float, color: Int = looks.text, bold: Boolean = false) = TextView(context).apply {
        text = words
        textSize = size
        setTextColor(color)
        paint.isFakeBoldText = bold
    }

    private fun LinearLayout.line(view: View, top: Int = 0, side: Int = 0) =
        addView(view, LinearLayout.LayoutParams(-1, -2).apply { setMargins(looks.dp(side), looks.dp(top), looks.dp(side), 0) })

    private fun divider() = View(context).apply { setBackgroundColor(looks.soft) }

    private fun fill(chosen: Int) {
        val trip = trips[chosen]
        body.removeAllViews()
        body.setBackgroundColor(looks.card or 0xFF000000.toInt())

        // Back, and the ways to choose between.
        val bus = trips.any { way -> way.rides.any { it.bus } }
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(looks.pill("‹", 22f, looks.soft).apply { elevation = 0f; setOnClickListener { dismiss() } })
        trips.forEachIndexed { i, way ->
            val name = if (bus) way.rides.joinToString("→") { it.line } else if (i == 0) "최적" else "최소환승"
            val words = "$name  ${duration(way.door, true)}"
            val tab = looks.pill(words, 13f, if (i == chosen) looks.accent else looks.soft, if (i == chosen) looks.onAccent else looks.text)
            tab.elevation = 0f
            tab.maxLines = 1
            tab.setOnClickListener { fill(i) }
            top.addView(tab, LinearLayout.LayoutParams(-2, -2).apply { marginStart = looks.dp(8) })
        }
        body.line(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(top) }, 10, 12)

        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        list.line(text(duration(trip.door, true), 30f, bold = true), 14, 20)
        val cost = fare(trip)?.let { "  ·  약 ${"%,d".format(it)}원" }.orEmpty()
        list.line(text("${clock.format(at(trip.hold))} – ${clock.format(at(trip.seconds))}$cost", 15f, looks.faint), 2, 20)
        if (trainsOver(trip)) list.line(text(OVER, 15f, android.graphics.Color.rgb(229, 72, 77), true), 6, 20)
        else if (trip.rides.first().scheduled && !planned) list.line(text(leaveWords(trip), 14f, looks.accent, true), 6, 20)
        list.line(TripBar(context, looks, trip), 14, 20)
        list.addView(divider(), LinearLayout.LayoutParams(-1, looks.dp(8)).apply { topMargin = looks.dp(16) })
        steps(list, trip)
        val note = if (trip.rides.any { it.bus }) "배차간격과 그 시간대 평소 기록으로 어림했어. 실시간 위치는 몰라."
        else if (trip.rides.all { it.scheduled }) "열차 시간표 기준이야. 지연·임시 운행과 음력 공휴일은 반영 안 돼."
        else "시간표가 없거나 막차가 지난 구간은 거리로 어림했어."
        list.line(text(note, 12f, looks.faint), 14, 20)
        list.addView(View(context), LinearLayout.LayoutParams(-1, looks.dp(20)))
        body.addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))

        // Always in view: how long, when they arrive, and what to do next.
        body.addView(divider(), LinearLayout.LayoutParams(-1, looks.dp(1)))
        val bottom = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val sum = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sum.line(text(duration(trip.door, true), 18f, looks.accent, true))
        sum.line(text("${clock.format(at(trip.seconds))} 도착", 13f, looks.accent))
        bottom.addView(sum, LinearLayout.LayoutParams(0, -2, 1f))
        bottom.addView(looks.pill("지도 보기", 15f, looks.soft).apply { elevation = 0f; setOnClickListener { dismiss(); onMap() } })
        if (walk != null) {
            val go = looks.pill("안내 시작", 15f, looks.accent, looks.onAccent).apply { elevation = 0f; setOnClickListener { dismiss(); walk.invoke() } }
            bottom.addView(go, LinearLayout.LayoutParams(-2, -2).apply { marginStart = looks.dp(8) })
        }
        body.line(bottom, 10, 16)
        body.addView(View(context), LinearLayout.LayoutParams(-1, looks.dp(10)))
    }

    /** One row: the line down the side with its time, and what happens there. */
    private fun row(list: LinearLayout, rail: Rail, time: Double?, content: LinearLayout.() -> Unit) {
        val row = LinearLayout(context)
        val side = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        side.addView(rail, LinearLayout.LayoutParams(looks.dp(30), 0, 1f))
        row.addView(side, LinearLayout.LayoutParams(looks.dp(36), -1))
        val when_ = text(time?.let { short.format(at(it)) }.orEmpty(), 12f, looks.faint).apply { setPadding(0, looks.dp(4), 0, 0) }
        row.addView(when_, LinearLayout.LayoutParams(looks.dp(40), -2))
        val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(looks.dp(6), looks.dp(2), 0, looks.dp(20)) }
        words.content()
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { setMargins(looks.dp(10), 0, looks.dp(16), 0) })
    }

    private fun foot(mark: String?, ring: Int = looks.faint) = Rail(context, looks.faint, true, mark, ring, looks.card or 0xFF000000.toInt())

    private fun train(ride: Ride, mark: String?) =
        Rail(context, lineColour(ride), false, mark, lineColour(ride), looks.card or 0xFF000000.toInt())

    private fun metres(meters: Double) = "도보 ${MapActivity.distance(meters)} · ${minutes(meters / WALK)}"

    /** The next trains from this platform that go their way; the one the times are built on stands out. */
    private fun trains(leg: Timed): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = looks.rounded(looks.soft, 12)
            setPadding(looks.dp(12), looks.dp(8), looks.dp(12), looks.dp(8))
        }
        val ride = leg.ride
        // From when they reach the platform.
        val there = opened.plusSeconds((leg.boards - ride.wait).toLong())
        val ready = there.truncatedTo(ChronoUnit.MINUTES).let { if (it < there) it.plusMinutes(1) else it }
        val coming = Timetable.of(context)?.upcoming(ride.line, ride.stops.first().name, ride.stops.last().name, ready).orEmpty()
        coming.forEachIndexed { i, train ->
            val leaves = ready.plusMinutes(train.time.toLong())
            val from = ChronoUnit.MINUTES.between(opened, leaves)
            val express = if (train.express) "  급행" else ""
            val words = "${leaves.format(DateTimeFormatter.ofPattern("HH:mm"))}   ${from}분 후   ${train.last}행$express"
            box.line(text(words, 14f, if (i == 0) looks.text else looks.faint, i == 0), if (i == 0) 0 else 4)
        }
        return box
    }

    private fun steps(list: LinearLayout, trip: Trip) {
        val times = timed(trip)
        val first = times.first().ride.stops.first()
        fun stop(ride: Ride, name: String) = if (ride.bus) name else "${name}역"
        list.addView(View(context), LinearLayout.LayoutParams(-1, looks.dp(16)))
        row(list, foot("출", looks.accent), trip.hold) {
            line(text(from, 17f, bold = true))
            line(text(stop(times.first().ride, first.name) + (trip.exitIn?.let { " ${it.number}번 출구" } ?: "") + "까지", 14f, looks.faint), 4)
            line(text(metres(trip.walkTo), 14f, looks.faint), 2)
        }
        times.forEachIndexed { i, leg ->
            val ride = leg.ride
            row(list, train(ride, "🚇"), leg.boards) {
                line(text("${ride.said}  ${stop(ride, ride.stops.first().name)} 승차", 17f, lineColour(ride), true))
                line(text("${stop(ride, ride.stops[1].name)} 방면", 14f, looks.faint), 4)
                if (ride.bus) line(text("대기 약 ${minutes(ride.wait)}", 14f, looks.accent, true), 4)
                if (ride.scheduled) line(trains(leg), 10)
            }
            row(list, train(ride, null), null) {
                val between = ride.stops.drop(1).dropLast(1).joinToString("\n") { "· ${it.name}" }
                val names = text(between, 13f, looks.faint).apply { visibility = View.GONE; setLineSpacing(0f, 1.3f) }
                val count = "${ride.count}개 ${if (ride.bus) "정류장" else "역"} 이동 · ${minutes(ride.seconds)}"
                val head = text(if (between.isEmpty()) count else "$count  ⌄", 15f)
                if (between.isNotEmpty()) {
                    head.setOnClickListener {
                        val open = names.visibility != View.VISIBLE
                        names.visibility = if (open) View.VISIBLE else View.GONE
                        head.text = "$count  " + if (open) "⌃" else "⌄"
                    }
                }
                line(head)
                line(names, 6)
            }
            val off = ride.stops.last()
            row(list, foot("🚶"), leg.leaves) {
                line(text("${stop(ride, off.name)} 하차", 17f, bold = true))
                if (i < times.lastIndex) {
                    line(text("${times[i + 1].ride.said}으로 환승 · 도보 약 ${minutes(times[i + 1].ride.change)} · 대기 ${minutes(times[i + 1].ride.wait)}", 14f, looks.faint), 4)
                } else {
                    trip.exitOut?.let { line(text("${it.number}번 출구로 나가기", 14f, looks.faint), 4) }
                    line(text(metres(trip.walkFrom), 14f, looks.faint), 2)
                }
            }
        }
        row(list, Rail(context, 0, true, "도", looks.accent, looks.card or 0xFF000000.toInt()), trip.seconds) {
            line(text("$to 도착", 17f, bold = true))
        }
    }
}
