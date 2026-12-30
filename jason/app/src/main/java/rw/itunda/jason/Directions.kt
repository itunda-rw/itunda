package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private fun allowed(context: Context) =
    context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Where the phone is, as fresh as it can tell within a few seconds. */
@SuppressLint("MissingPermission")
private suspend fun whereAmI(context: Context): Location? {
    if (!allowed(context)) return null
    val manager = context.getSystemService(LocationManager::class.java)
    val last = manager.getProviders(true).mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    if (last != null && System.currentTimeMillis() - last.time < 5 * 60_000) return last
    if (Build.VERSION.SDK_INT < 30) return last
    val provider = listOf(LocationManager.FUSED_PROVIDER.takeIf { Build.VERSION.SDK_INT >= 31 }, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .firstOrNull { it != null && it in manager.getProviders(true) } ?: return last
    val now = withTimeoutOrNull(8_000) {
        suspendCancellableCoroutine<Location?> { waiting ->
            val stop = CancellationSignal()
            waiting.invokeOnCancellation { stop.cancel() }
            runCatching { manager.getCurrentLocation(provider, stop, context.mainExecutor) { waiting.resume(it) } }
                .onFailure { waiting.resume(null) }
        }
    }
    return now ?: last
}

private fun spot(context: Context, name: String): Spot? =
    SavedPlaces.named(context, name) ?: name.removeSuffix("역").takeIf { it != name }?.let { short -> PlaceSearch.find(context, short).firstOrNull { it.kind == "station" && it.name == short } }
        ?: PlaceSearch.find(context, name).firstOrNull()
        ?: name.removeSuffix("역").takeIf { it != name }?.let { PlaceSearch.find(context, it).firstOrNull() }

fun duration(seconds: Double, korean: Boolean): String {
    val minutes = (seconds / 60).roundToInt().coerceAtLeast(1)
    val h = minutes / 60
    val m = minutes % 60
    return if (korean) listOfNotNull("${h}시간".takeIf { h > 0 }, "${m}분".takeIf { m > 0 }).joinToString(" ")
    else listOfNotNull("$h h".takeIf { h > 0 }, "$m min".takeIf { m > 0 }).joinToString(" ")
}

/** The walk and the drive in words. */
fun routeText(name: String, walk: Way?, drive: Way?, korean: Boolean, trip: Trip? = null): String {
    val parts = listOfNotNull(
        trip?.let { (if (korean) "지하철로 " else "by subway ") + duration(it.seconds, korean) + " (" + it.rides.joinToString(" → ") { r -> r.line } + ")" },
        walk?.let { (if (korean) "걸어서 " else "walking ") + duration(it.seconds, korean) + " (" + MapActivity.distance(it.meters) + ")" },
        drive?.let { (if (korean) "차로 " else "driving ") + duration(it.seconds, korean) + " (" + MapActivity.distance(it.meters) + ")" },
    )
    val cars = if (drive == null) "" else if (korean) " 차는 서울 근처면 이 시간대 평소 교통을 반영했어." else " Near Seoul, driving allows for usual traffic at this hour, not live."
    return if (korean) "${name}까지 ${parts.joinToString(", ")} 정도야. 열차 시간표와 버스는 빼고 계산한 거야.$cars"
    else "To $name it's about ${parts.joinToString(", ")}. That leaves out train timetables and buses.$cars"
}

/** Walking and driving directions, worked out on the phone. */
object Directions {
    @Volatile private var loaded: Router? = null

    /** Null until the map has been downloaded. Call off the main thread. */
    fun router(context: Context): Router? = loaded ?: synchronized(this) {
        loaded ?: runCatching {
            RandomAccessFile(MapStore.roads(context), "r").use { Router(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
        }.getOrNull()?.also { loaded = it }
    }

    /** Opens the map, where the download is offered, when there is none yet. */
    private fun missing(context: Context, korean: Boolean, say: (String) -> Unit): Boolean {
        if (MapStore.ready(context)) return false
        MapActivity.open(context)
        say(if (korean) "먼저 지도를 받아야 해. 지도 화면에서 '받기'를 눌러줘." else "I need the map first. Tap Download on the map screen.")
        return true
    }

    fun answer(context: Context, scope: CoroutineScope, ask: RouteAsk, savedMinutes: Int?, korean: Boolean, say: (String) -> Unit, offer: (Action) -> Unit = {}) {
        fun tr(en: String, ko: String) = if (korean) ko else en
        if (savedMinutes == null && missing(context, korean, say)) return
        scope.launch {
            val target = withContext(Dispatchers.IO) { spot(context, ask.to) }
            val told = savedMinutes?.let { tr("You told me it takes $it minutes to ${ask.to}. ", "${ask.to}까지 ${it}분 걸린다고 했잖아. ") }.orEmpty()
            if (target == null) {
                return@launch say(told.ifEmpty { tr("I can't find ${ask.to} on my map. Try its exact name.", "지도에서 '${ask.to}' 못 찾았어. 정확한 이름으로 말해줄래?") }.trim())
            }
            val start: Pair<Double, Double>? = if (ask.from.isNotEmpty()) {
                withContext(Dispatchers.IO) { spot(context, ask.from) }?.let { it.lat to it.lon }
            } else {
                whereAmI(context)?.let { it.latitude to it.longitude }
            }
            if (start == null) {
                if (ask.from.isNotEmpty()) return@launch say(told + tr("I can't find ${ask.from} on my map.", "지도에서 '${ask.from}' 못 찾았어."))
                if (!allowed(context)) MapActivity.open(context)
                return@launch say(
                    told + tr("I don't know where you are. Allow location on the map, or say where from.", "지금 위치를 몰라. 지도에서 위치를 허용하거나 '서울역에서 ${ask.to}까지 얼마나 걸려'처럼 말해줘."),
                )
            }
            val arrive = ask.arrive
            if (arrive != null) {
                val now = java.time.LocalDateTime.now()
                val by = arrivalTime(arrive, ask.day, now)
                val there = withContext(Dispatchers.IO) { arrivals(context, start, target, by, now) }
                val options = there.options()
                say(told + arrivalWords(target.name, by, now, options, korean))
                leaveCall(target.name, options, now, korean)?.let(offer)
                return@launch
            }
            if (ask.mode == null) {
                val trains = withContext(Dispatchers.IO) {
                    runCatching { Trains.journeys(context, start.first, start.second, target.lat, target.lon) }.getOrDefault(emptyList())
                }
                if (trains.isNotEmpty()) {
                    if (ask.show) MapActivity.open(context, target)
                    return@launch say(told + railWords(target.name, trains.first(), korean))
                }
            }
            val trip = if (ask.mode == null) {
                withContext(Dispatchers.IO) { Transit.subway(context)?.ways(context, start.first, start.second, target.lat, target.lon)?.firstOrNull() }
            } else {
                null
            }
            if (ask.train) {
                if (trip == null) return@launch say(told + tr("I can't find a subway way there.", "거기는 지하철로 가는 길을 못 찾았어."))
                if (ask.show) MapActivity.open(context, target)
                return@launch say(
                    told + if (trainsOver(trip)) {
                        "${tr("The trains have stopped for part of that way.", OVER)} "
                    } else if (trip.rides.all { it.scheduled }) {
                        tr("About ${duration(trip.door, false)} to ${target.name} by subway, going by the timetable.", "${target.name}까지 지하철로 ${duration(trip.door, true)} 정도야. ${leaveWords(trip)}")
                    } else {
                        tr("About ${duration(trip.door, false)} to ${target.name} by subway, not counting timetables.", "${target.name}까지 지하철로 ${duration(trip.door, true)} 정도야. 열차 시간표는 빼고 계산했어.")
                    } +
                        (if (korean) Timetable.of(context)?.lastLeg(trip, java.time.LocalDateTime.now())?.let { "\n" + lastWords(it) }.orEmpty() else "") +
                        "\n" + tripSteps(trip, korean),
                )
            }
            val (walk, drive) = withContext(Dispatchers.Default) {
                val router = router(context)
                fun go(how: By) = router?.route(start.first, start.second, target.lat, target.lon, how)
                    ?.let { if (how == By.Drive) Traffic.slowed(context, it, start, java.time.LocalDateTime.now()) else it }
                (if (ask.mode != By.Drive) go(By.Walk) else null) to (if (ask.mode != By.Walk) go(By.Drive) else null)
            }
            if (walk == null && drive == null && trip == null) {
                return@launch say(told + tr("I couldn't work out a way there. I only find walks up to 30 km.", "가는 길을 못 찾았어. 걷기는 30km까지만 찾아."))
            }
            // The map's own card picks a way and draws it.
            if (ask.show) MapActivity.open(context, target)
            say(told + routeText(target.name, walk, drive, korean, trip.takeIf { walk == null || it == null || it.seconds < walk.seconds }))
        }
    }

    /** Where the phone is now, or null without permission or a fix. */
    suspend fun here(context: Context): Location? = whereAmI(context)

    /** The closest of a kind of place, listed in the chat and marked on the map. */
    fun nearby(context: Context, scope: CoroutineScope, what: Around, korean: Boolean, say: (String) -> Unit) {
        fun tr(en: String, ko: String) = if (korean) ko else en
        if (missing(context, korean, say)) return
        scope.launch {
            val here = whereAmI(context)
            if (here == null) {
                if (!allowed(context)) MapActivity.open(context)
                return@launch say(tr("I don't know where you are. Allow location on the map and ask again.", "지금 위치를 몰라. 지도에서 위치를 허용하고 다시 물어봐."))
            }
            val found = withContext(Dispatchers.IO) { PlaceSearch.around(context, what.kinds, here.latitude, here.longitude) }
            if (found.isEmpty()) {
                return@launch say(tr("I don't see any within 3 km on my map.", "내 지도에는 3km 안에 ${what.label}이(가) 안 보여."))
            }
            val list = found.joinToString("\n") {
                "${it.name} · ${MapActivity.distance(PlaceSearch.meters(here.latitude, here.longitude, it.lat, it.lon))}"
            }
            MapActivity.open(context, found.first(), others = found.drop(1))
            say(tr("Closest ones, in a straight line:", "가까운 ${what.label}, 직선거리야:") + "\n" + list)
        }
    }

    /** A rough time to somewhere named in an event, or null. Only an exact name counts. */
    suspend fun estimate(context: Context, title: String, korean: Boolean): String? {
        val target = withContext(Dispatchers.IO) {
            (listOf(title) + title.split(' ').filter { it.length >= 2 }).firstNotNullOfOrNull { word ->
                PlaceSearch.find(context, word).firstOrNull { it.name == word }
            }
        } ?: return null
        val here = whereAmI(context) ?: return null
        return withContext(Dispatchers.Default) {
            val router = router(context) ?: return@withContext null
            val walk = router.route(here.latitude, here.longitude, target.lat, target.lon, By.Walk)
            val drive = router.route(here.latitude, here.longitude, target.lat, target.lon, By.Drive)
            if (walk == null && drive == null) null else routeText(target.name, walk, drive, korean)
        }
    }
}
