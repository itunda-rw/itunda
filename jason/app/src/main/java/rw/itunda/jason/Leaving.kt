package rw.itunda.jason

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil
import org.json.JSONObject

/** How long to allow for an event and how to get there, worked out from the map and the timetables. */
data class Estimate(val minutes: Int, val how: String, val spot: Spot)

private const val BUFFER = 8 // minutes spare: shoes, a lift, a train just missed
private const val SHORT_WALK = 20 * 60.0
private const val AHEAD = 18L // hours of events looked at
private const val BESIDE = 1_000.0 // "the cafe by the station": this close to the station
private const val ONE_PLACE = 500.0 // matches this close together are the same place
private const val SEEN_FOR = 3 * 60 * 60 * 1000L
private const val FRESH_FOR = 20 * 60 * 1000L
private val AFTER_NAME = Regex("(에서|으로|에|로)$")
private val BY_SOMEWHERE = Regex("^(.{2,}?)\\s*(?:근처|주변|부근|앞|옆)(?:\\s+(.*))?$")

/** What an event might call where it is, likeliest first: its location, then words of its title. */
fun placeNames(event: Event): List<String> {
    val located = event.place?.substringBefore(',')?.substringBefore('(')?.trim().orEmpty()
    val words = event.title.split(' ', ',', '·', '/').map { it.trim().replace(AFTER_NAME, "") }.filter { it.length >= 3 }
    return (listOf(located, located.removeSuffix("역")) + words).filter { it.length >= 2 }.distinct()
}

private fun apart(a: Spot, b: Spot) = PlaceSearch.meters(a.lat, a.lon, b.lat, b.lon)

/**
 * The place an event means, or null rather than a wrong guess: a saved name, an exact one, something
 * beside one of those, or a longer name that only matches in one spot.
 */
fun resolvePlace(event: Event, saved: (String) -> Spot?, find: (String) -> List<Spot>): Spot? {
    fun exact(name: String) = saved(name) ?: find(name).firstOrNull { it.name == name }
    val located = event.place?.substringBefore(',')?.substringBefore('(')?.trim().orEmpty()
    for (text in listOf(located, event.title)) {
        val beside = BY_SOMEWHERE.find(text) ?: continue
        val (first, rest) = beside.destructured
        val anchor = placeNames(Event(first, event.start, event.end)).firstNotNullOfOrNull(::exact) ?: exact(first) ?: continue
        val there = rest.trim().takeIf { it.length >= 2 }?.let { name -> find(name).filter { apart(it, anchor) <= BESIDE } }
        return there?.minByOrNull { apart(it, anchor) } ?: anchor
    }
    placeNames(event).firstNotNullOfOrNull(::exact)?.let { return it }
    val whole = located.ifEmpty { return null }
    return listOf(whole, whole.removeSuffix("점")).distinct().firstNotNullOfOrNull { name ->
        val found = find(name)
        found.firstOrNull()?.takeIf { first -> found.all { apart(it, first) <= ONE_PLACE } }
    }
}

/** A way of getting there: seconds from door to door, and a few words on how. */
data class Going(val seconds: Double, val how: String)

/**
 * Minutes to allow before [start]: a short walk if it is one, else transit as it runs at about that time,
 * else by car. [transit] is asked twice, the second time for the moment the first answer says to set out.
 */
fun allow(start: LocalDateTime, walk: Going?, transit: (LocalDateTime) -> Going?, drive: () -> Going?): Pair<Int, String>? {
    fun minutes(going: Going) = ceil(going.seconds / 60).toInt() + BUFFER
    if (walk != null && walk.seconds <= SHORT_WALK) return minutes(walk) to walk.how
    val first = transit(start.minusHours(1))
    val going = first?.let { transit(start.minusMinutes(minutes(it).toLong())) ?: it } ?: drive() ?: walk ?: return null
    return minutes(going) to going.how
}

/** Works out and remembers how long to allow for the events coming up. Everything stays on the phone. */
class Leaving(private val context: Context) {
    private val store = context.getSharedPreferences("leaving", Context.MODE_PRIVATE)

    private fun key(event: Event) = "${event.start}|${event.title}|${event.place.orEmpty()}"

    fun estimate(event: Event): Estimate? {
        val saved = store.getString(key(event), null) ?: return null
        return runCatching {
            val o = JSONObject(saved)
            val spot = Spot(o.getString("name"), "", "", o.getDouble("lat"), o.getDouble("lon"))
            Estimate(o.getInt("minutes"), o.getString("how"), spot)
        }.getOrNull()
    }

    /** For the tests, and whenever the phone's position is known. */
    fun stand(lat: Double, lon: Double) =
        store.edit().putString("seen", "$lat,$lon,${System.currentTimeMillis()}").apply()

    /** Where they will likely set out from: where the phone is or lately was, else home. */
    private fun from(): Pair<Double, Double>? {
        look()?.let { stand(it.latitude, it.longitude) }
        val seen = store.getString("seen", null)?.split(',')
        if (seen != null && System.currentTimeMillis() - seen[2].toLong() < SEEN_FOR) return seen[0].toDouble() to seen[1].toDouble()
        return SavedPlaces.named(context, "집")?.let { it.lat to it.lon }
    }

    /** A new fix if the phone will give one, else a recent one. With the app closed this needs "all the time". */
    @SuppressLint("MissingPermission")
    private fun look(): Location? = runCatching {
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = manager.getProviders(true)
        val known = providers.mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
            ?.takeIf { System.currentTimeMillis() - it.time < SEEN_FOR }
        if (known != null && System.currentTimeMillis() - known.time < FRESH_FOR) return known
        if (Build.VERSION.SDK_INT < 30 || Looper.myLooper() == Looper.getMainLooper()) return known
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { it in providers } ?: return known
        val got = AtomicReference<Location?>()
        val waiting = CountDownLatch(1)
        manager.getCurrentLocation(provider, null, { it.run() }) { got.set(it); waiting.countDown() }
        waiting.await(8, TimeUnit.SECONDS)
        got.get() ?: known
    }.getOrNull()

    /** Whether any event has had its way worked out, so that knowing where they are is worth asking for. */
    fun used() = store.all.keys.any { it != "seen" }

    private fun destination(event: Event): Spot? =
        resolvePlace(event, { SavedPlaces.named(context, it) }) { PlaceSearch.find(context, it) }

    private fun fresh(event: Event) = store.getString(key(event), null)
        ?.let { runCatching { System.currentTimeMillis() - JSONObject(it).getLong("at") < FRESH_FOR }.getOrNull() } == true

    /** Works out the events of the next hours, and says whether anything changed. Slow: never on the main thread. */
    fun refresh(events: List<Event>, now: LocalDateTime): Boolean {
        val coming = events.filter { !it.allDay && it.start > now && Duration.between(now, it.start).toHours() < AHEAD }
        if (!MapStore.ready(context)) return false
        val keep = events.map(::key).toSet() + "seen"
        store.all.keys.filter { it !in keep }.forEach { store.edit().remove(it).apply() }
        val start = from() ?: return false
        var changed = false
        for (event in coming.take(4).filterNot(::fresh)) {
            val goal = runCatching { destination(event) }.getOrNull() ?: continue
            val (minutes, how) = runCatching { plan(start, goal, event.start, now) }.getOrNull() ?: continue
            val o = JSONObject().put("minutes", minutes).put("how", how)
                .put("name", goal.name).put("lat", goal.lat).put("lon", goal.lon).put("at", System.currentTimeMillis())
            store.edit().putString(key(event), o.toString()).apply()
            changed = true
        }
        return changed
    }

    private fun plan(start: Pair<Double, Double>, goal: Spot, at: LocalDateTime, now: LocalDateTime): Pair<Int, String>? {
        if (Trains.far(start.first, start.second, goal.lat, goal.lon)) {
            val train = Trains.arrivingBy(context, start.first, start.second, goal.lat, goal.lon, at.minusMinutes(BUFFER.toLong()), now) ?: return null
            val first = train.legs.first()
            val minutes = Duration.between(train.leave, at).toMinutes().toInt()
            return minutes to "${first.kind} ${first.number} ${first.from}역 ${railClock(first.leaves)}"
        }
        val router = Directions.router(context) ?: return null
        fun road(by: By, how: String) = router.route(start.first, start.second, goal.lat, goal.lon, by)?.let { Going(it.seconds, how) }
        fun transit(leave: LocalDateTime): Going? {
            val subway = Transit.subway(context)?.ways(context, start.first, start.second, goal.lat, goal.lon, leave).orEmpty()
                .filter { !trainsOver(it) }
            val bus = BusData.bus(context)?.journeys(start.first, start.second, goal.lat, goal.lon, leave).orEmpty()
            val best = (subway + bus).minByOrNull { it.door } ?: return null
            val first = best.rides.first()
            val boards = if (first.bus) "${first.stops.first().name}에서 ${first.said}" else "${first.stops.first().name}역 ${first.line}"
            return Going(best.door, boards)
        }
        fun drive() = router.route(start.first, start.second, goal.lat, goal.lon, By.Drive)
            ?.let { Going(Traffic.slowed(context, it, start, at.minusSeconds(it.seconds.toLong())).seconds, "차로") }
        return allow(at, road(By.Walk, "걸어서"), ::transit, ::drive)
    }

    /** Opens the map at the event's place, with the ways there. */
    fun map(spot: Spot): PendingIntent = PendingIntent.getActivity(
        context, spot.name.hashCode(),
        Intent(context, MapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("name", spot.name).putExtra("lat", spot.lat).putExtra("lon", spot.lon),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Under an event in a briefing: when to leave by the estimate, where nothing was told. */
fun leaveNote(event: Event, estimate: Estimate?, korean: Boolean): String {
    if (estimate == null || event.allDay) return ""
    val leave = event.start.toLocalTime().minusMinutes(estimate.minutes.toLong())
    return if (korean) " (${koTime(leave)} 출발, ${estimate.how})" else " (leave at ${clockText(leave)}, ${estimate.how})"
}
