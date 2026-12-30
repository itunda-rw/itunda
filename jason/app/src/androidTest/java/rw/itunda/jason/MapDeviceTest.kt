package rw.itunda.jason

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class MapDeviceTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION, "android.permission.POST_NOTIFICATIONS")

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** The real download, from the release, the way a phone does it. */
    @Before fun getTheMap() {
        if (MapStore.ready(context)) return
        val started = System.currentTimeMillis()
        assertTrue("no room for the map", MapStore.download(context))
        while (MapStore.state(context) != MapStore.State.Ready) {
            val state = MapStore.state(context)
            assertTrue("map download: $state", state is MapStore.State.Running || state == MapStore.State.Ready)
            assertTrue("map download too slow: $state", System.currentTimeMillis() - started < 600_000)
            Thread.sleep(2_000)
        }
        Log.i("JasonSmoke", "map downloaded in ${System.currentTimeMillis() - started} ms")
    }

    @Test fun worksOutWhenToLeaveForAnEvent() {
        val now = java.time.LocalDateTime.of(2026, 12, 31, 9, 0)
        val event = Event("인터뷰", now.plusHours(5), now.plusHours(6), place = "서울역")
        val leaving = Leaving(context)
        leaving.stand(37.4340, 127.1300)
        val began = System.currentTimeMillis()
        leaving.refresh(listOf(event), now)
        val estimate = leaving.estimate(event)
        Log.i("JasonShot", "leave for 서울역: ${estimate?.minutes} min, ${estimate?.how}, ${System.currentTimeMillis() - began} ms")
        assertTrue("no estimate", estimate != null)
        assertTrue("${estimate!!.minutes}", estimate.minutes in 30..150)
    }

    @Test fun takesATrainForAnEventFarAway() {
        val now = java.time.LocalDateTime.of(2027, 1, 4, 6, 0)
        val event = Event("미팅", now.plusHours(9), now.plusHours(10), place = "부산역")
        val leaving = Leaving(context)
        leaving.stand(37.4340, 127.1300)
        val began = System.currentTimeMillis()
        leaving.refresh(listOf(event), now)
        val estimate = leaving.estimate(event)
        Log.i("JasonShot", "leave for 부산역: ${estimate?.minutes} min, ${estimate?.how}, ${System.currentTimeMillis() - began} ms")
        assertTrue("no estimate", estimate != null)
        assertTrue("${estimate!!.minutes}", estimate.minutes in 180..400)
    }

    @Test fun answersWhenToLeaveInTheChat() {
        val now = java.time.LocalDateTime.of(2027, 1, 4, 9, 0)
        val by = now.withHour(15)
        val station = PlaceSearch.find(context, "서울역").first { it.name == "서울역" }
        val there = arrivals(context, 37.4340 to 127.1300, station, by, now)
        val said = arrivalWords("서울역", by, now, there.options(), true)
        said.lines().forEach { Log.i("JasonShot", "chat-arrive $it") }
        assertTrue(said, there.options().size >= 3 && there.options().all { it.arrive <= by && it.leave >= now })
    }

    @Test fun findsRealPlacesInTheBuiltList() {
        for (query in listOf("강남", "서울역", "Gyeongbokgung", "해운대", "제주공항")) {
            val started = System.currentTimeMillis()
            val found = PlaceSearch.find(context, query)
            Log.i("JasonSmoke", "map '$query': ${found.take(3).map { "${it.name}/${it.kind}" }} in ${System.currentTimeMillis() - started} ms")
            assertTrue("nothing for $query", found.isNotEmpty() || query == "서울역" || query == "제주공항")
        }
    }

    @Test fun findsTheWayAcrossSeoul() {
        var started = System.currentTimeMillis()
        val router = Directions.router(context)!!
        Log.i("JasonSmoke", "roads loaded in ${System.currentTimeMillis() - started} ms")
        for (how in By.entries) {
            started = System.currentTimeMillis()
            // Seoul Station to Gangnam Station: about 8 km in a straight line, across the river.
            val way = router.route(37.5547, 126.9707, 37.4979, 127.0276, how)!!
            Log.i("JasonSmoke", "$how: ${way.meters.toInt()} m, ${(way.seconds / 60).toInt()} min in ${System.currentTimeMillis() - started} ms")
            assertTrue("$how ${way.meters}", way.meters in 8_000.0..18_000.0)
        }
    }

    @Test fun findsTheWayToBusanAndACafe() {
        val router = Directions.router(context)!!
        var started = System.currentTimeMillis()
        // Seoul Station to Busan Station: about 325 km in a straight line.
        val way = router.route(37.5547, 126.9707, 35.1151, 129.0414, By.Drive)!!
        Log.i("JasonSmoke", "Busan: ${way.meters.toInt()} m, ${(way.seconds / 60).toInt()} min, ${way.turns.size} turns in ${System.currentTimeMillis() - started} ms")
        assertTrue("${way.meters}", way.meters in 325_000.0..480_000.0)
        started = System.currentTimeMillis()
        val cafes = PlaceSearch.around(context, setOf("cafe"), 37.4979, 127.0276)
        Log.i("JasonSmoke", "cafes: ${cafes.map { it.name }} in ${System.currentTimeMillis() - started} ms")
        assertTrue(cafes.isNotEmpty())
    }

    /** Prints what is on the screen into the log, small, so that the look can be checked from the build. */
    private fun shot(name: String) {
        Thread.sleep(6000)
        val full = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val small = Bitmap.createScaledBitmap(full, 420, full.height * 420 / full.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
        val parts = Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(3000)
        parts.forEachIndexed { i, part -> Log.i("JasonShot", "$name $i ${parts.size} $part") }
        Thread.sleep(500)
    }

    @Test fun picturesOfTheChat() {
        ActivityScenario.launch(MainActivity::class.java).use { shot("chat") }
    }

    @Test fun picturesOfTheMap() {
        val prefs = context.getSharedPreferences("map", Context.MODE_PRIVATE)
        for (dark in listOf(false, true)) {
            prefs.edit().putBoolean("dark", dark).commit()
            val look = if (dark) "dark" else "light"
            ActivityScenario.launch(MapActivity::class.java).use { scenario ->
                for (i in 1..100) {
                    var ready = false
                    scenario.onActivity { ready = it.ready }
                    if (ready) break
                    Thread.sleep(200)
                }
                scenario.onActivity { it.move(37.4979, 127.0276, 16.3) }
                Thread.sleep(8_000)
                var drawn = ""
                scenario.onActivity { drawn = it.drawn() }
                // The badged stations arrive after the line data has been read.
                for (i in 1..100) {
                    if ("stops=0" !in drawn) break
                    Thread.sleep(200)
                    scenario.onActivity { drawn = it.drawn() }
                }
                assertTrue("no badged stations: $drawn", "stops=0" !in drawn)
                Log.i("JasonShot", "drawn: $drawn")
                // Buildings and shops only exist in the closest tiles: none drawn means those failed to draw.
                assertTrue(drawn, "building=0," !in drawn && "poi-dot=0," !in drawn && "side=0," !in drawn)
                shot("$look-street")
                if (!dark) {
                    var numbers = 0
                    scenario.onActivity { it.move(37.4979, 127.0276, 17.0) }
                    Thread.sleep(2500)
                    shot("$look-bus-stops")
                    val bus = BusData.bus(context)!!
                    val stop = bus.near(37.4979, 127.0276).map { bus.stops[it] }.first { bus.from(it.lat, it.lon).isNotEmpty() }
                    scenario.onActivity { it.select(Spot(stop.name, "", "bus_stop", stop.lat, stop.lon)) }
                    Thread.sleep(2500)
                    shot("$look-bus-card")
                    scenario.onActivity { it.card.openRoute?.invoke() }
                    Thread.sleep(2500)
                    shot("$look-bus-route")
                    var keys: android.app.Dialog? = null
                    scenario.onActivity { keys = liveKeys(it) }
                    Thread.sleep(800)
                    shot("$look-keys")
                    scenario.onActivity { keys?.dismiss(); it.card.hide() }
                }
                scenario.onActivity { it.move(37.53, 126.99, 12.2) }
                shot("$look-city")
                // Standing at City Hall, so that the card has a way to show.
                scenario.onActivity { it.standingAt = 37.5663 to 126.9779; it.select(Spot("서울역", "Seoul Station", "station", 37.5547, 126.9707)) }
                Thread.sleep(3000) // The timetable is read the first time a station is opened.
                shot("$look-place")
                scenario.onActivity { showEnds?.invoke() }
                shot("$look-ends")
                scenario.onActivity { it.standingAt = 37.4979 to 127.0276; it.select(Spot("홍대입구", "Hongik Univ.", "station", 37.5572, 126.9245)) }
                var train = false
                for (i in 1..100) {
                    scenario.onActivity { train = it.card.pickTrain != null }
                    if (train) break
                    Thread.sleep(200)
                }
                assertTrue("no train offered", train)
                scenario.onActivity { it.card.pickTrain?.invoke() }
                shot("$look-subway")
                // From near 모란 to 서울역: the trip shown beside Naver's, which changes twice.
                scenario.onActivity { it.standingAt = 37.4340 to 127.1300; it.select(Spot("서울역", "Seoul Station", "station", 37.5547, 126.9707)) }
                train = false
                for (i in 1..100) {
                    scenario.onActivity { train = it.card.openTrip != null }
                    if (train) break
                    Thread.sleep(200)
                }
                var details: android.app.Dialog? = null
                scenario.onActivity { details = it.card.openTrip?.invoke() }
                shot("$look-trip")
                scenario.onActivity { details?.dismiss() }
                // A weekday morning, whatever the hour the tests run.
                val morning = java.time.LocalDateTime.of(2026, 12, 30, 8, 48)
                val early = Timetable.of(context)!!.choose(Transit.subway(context)!!.candidates(37.4340, 127.1300, 37.5547, 126.9707), morning)
                scenario.onActivity { details = it.card.tripAt(early, morning) }
                Thread.sleep(800)
                shot("$look-morning")
                scenario.onActivity { details?.dismiss() }
                scenario.onActivity { it.card.pickTrain?.invoke() }
                Thread.sleep(1500)
                shot("$look-ride")
                var route: RouteScreen? = null
                scenario.onActivity { route = it.card.directions(Spot("서울역", "Seoul Station", "station", 37.5547, 126.9707), 37.4340 to 127.1300) }
                var worked = false
                for (i in 1..100) {
                    scenario.onActivity { worked = route!!.worked }
                    if (worked) break
                    Thread.sleep(200)
                }
                assertTrue("no ways worked out", worked)
                shot("$look-route")
                scenario.onActivity { route!!.choose(3) }
                shot("$look-bus-ways")
                var steps: android.app.Dialog? = null
                var journey: Trip? = null
                scenario.onActivity { journey = route!!.firstBus; steps = route!!.details(0) }
                if (steps != null) {
                    Thread.sleep(800)
                    shot("$look-bus-trip")
                    scenario.onActivity { steps!!.dismiss() }
                }
                scenario.onActivity { route!!.choose(3); route!!.leaveAt(java.time.LocalDate.now().plusDays(1).atTime(7, 30)) }
                for (i in 1..100) {
                    scenario.onActivity { worked = route!!.worked }
                    if (worked) break
                    Thread.sleep(200)
                }
                assertTrue("no ways worked out for tomorrow", worked)
                shot("$look-planned")
                scenario.onActivity { route!!.choose(0); route!!.leaveAt(java.time.LocalDate.now().plusDays(1).atTime(15, 0), true) }
                for (i in 1..150) {
                    scenario.onActivity { worked = route!!.worked }
                    if (worked) break
                    Thread.sleep(200)
                }
                assertTrue("no ways worked out to arrive by", worked)
                shot("$look-arrive")
                scenario.onActivity { route!!.leaveAt(null) }
                Thread.sleep(3000)
                scenario.onActivity { route!!.choose(1) }
                shot("$look-car")
                scenario.onActivity { route!!.edit(false) }
                shot("$look-search")
                scenario.onActivity { route!!.dismiss() }
                journey?.let { trip ->
                    val leg = trip.rides.first()
                    scenario.onActivity { it.tryRide(trip.between(Stop("", 37.4340, 127.1300), Stop("", 37.5547, 126.9707))) }
                    shot("$look-riding-map")
                    val posted = context.getSystemService(android.app.NotificationManager::class.java).activeNotifications
                    assertTrue("no ride notification", posted.any { it.id == 71 })
                    listOf(leg.stops[0], leg.stops[leg.stops.lastIndex - 1]).forEachIndexed { i, stop ->
                        if (i > 0) scenario.onActivity { it.pretend(leg.stops[1].lat, leg.stops[1].lon) }
                        scenario.onActivity { it.pretend(stop.lat, stop.lon) }
                        shot("$look-riding-$i")
                    }
                    var words = ""
                    scenario.onActivity { words = it.guidance }
                    Log.i("JasonShot", "riding says: $words")
                    assertTrue(words, "내려" in words || "타" in words)
                    scenario.onActivity { it.stopGuide() }
                    Thread.sleep(1500)
                    val left = context.getSystemService(android.app.NotificationManager::class.java).activeNotifications
                    assertTrue("the ride notification stayed", left.none { it.id == 71 })
                }
                scenario.onActivity { it.standingAt = 37.5663 to 126.9779 }
                scenario.onActivity { it.tryGuide(Spot("서울역", "Seoul Station", "station", 37.5547, 126.9707), By.Drive) }
                Thread.sleep(1500)
                scenario.onActivity { it.pretend(37.5663, 126.9779) }
                Thread.sleep(4000)
                scenario.onActivity { it.pretend(37.5662, 126.9776) }
                shot("$look-guiding")
                scenario.onActivity { drawn = it.drawn() }
                Log.i("JasonShot", "drawn: $drawn")
                assertTrue(drawn, "building=0" !in drawn)
                scenario.onActivity { it.stopGuide() }
                scenario.onActivity { it.standingAt = 37.4979 to 127.0276; it.move(37.4979, 127.0276, 15.5) }
                Thread.sleep(1500)
                scenario.onActivity { it.around(setOf("cafe")) }
                var listed = 0
                for (i in 1..50) {
                    scenario.onActivity { listed = it.nearby.count }
                    if (listed > 0) break
                    Thread.sleep(200)
                }
                assertTrue("no cafes listed", listed > 0)
                Thread.sleep(1000)
                scenario.onActivity { it.nearby.moved() }
                shot("$look-cafes")
                // A long press names the spot after what is beside it.
                scenario.onActivity { it.standingAt = 37.4979 to 127.0276; it.pinned(37.4340, 127.1300) }
                Thread.sleep(3000)
                shot("$look-pin")
            }
        }
    }

    /** Indoors the position is often off by far more than a street: that must be said, not waited out in silence. */
    @Test fun aRoughPositionStillGetsAWay() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            for (i in 1..100) {
                var ready = false
                scenario.onActivity { ready = it.ready }
                if (ready) break
                Thread.sleep(200)
            }
            scenario.onActivity { it.tryGuide(Spot("서울역", "Seoul Station", "station", 37.5547, 126.9707), By.Drive) }
            Thread.sleep(1000)
            scenario.onActivity { it.pretend(37.5663, 126.9779, 250f) }
            Thread.sleep(5000)
            var words = ""
            scenario.onActivity { words = it.guidance }
            assertTrue(words, "±250" in words)
            // Working out the way takes longer on a busy machine, so wait for the result, not for a fixed time.
            for (i in 1..60) {
                scenario.onActivity { it.pretend(37.5663, 126.9779); words = it.guidance }
                if ("±" !in words && "m" in words) break
                Thread.sleep(500)
            }
            assertTrue(words, "±" !in words && "m" in words)
        }
    }

    /** The real lines: 강남 to 서울역 is a change from line 2 to line 4, or 9 to 4, in about half an hour. */
    @Test fun findsTheWayBySubway() {
        val trip = Transit.subway(context)!!.route(37.4979, 127.0276, 37.5547, 126.9707)!!
        Log.i("JasonShot", "trip: ${trip.seconds / 60} min ${tripSteps(trip, true).replace('\n', '/')}")
        assertTrue(trip.rides.joinToString { it.line }, trip.rides.any { it.line == "4호선" } || trip.rides.any { it.line == "1호선" })
        assertTrue("${trip.seconds}", trip.seconds in 20 * 60.0..42 * 60.0)
        val naver = Transit.subway(context)!!.route(37.4340, 127.1300, 37.5547, 126.9707)!!
        Log.i("JasonShot", "trip: ${naver.seconds / 60} min ${tripSteps(naver, true).replace('\n', '/')}")
        assertTrue(tripSteps(naver, true), naver.rides.first().line == "수인·분당선")
        assertTrue("${naver.seconds}", naver.seconds in 55 * 60.0..72 * 60.0)
        // By the timetable on a Wednesday at 8:48, to set beside Naver (8:52 to 10:00, by 2호선 and 4호선).
        val morning = java.time.LocalDateTime.of(2026, 12, 30, 8, 48)
        val timetable = Timetable.of(context)!!
        val found = timetable.choose(Transit.subway(context)!!.candidates(37.4340, 127.1300, 37.5547, 126.9707), morning)
        found.forEach { way ->
            val legs = timed(way).joinToString { "${it.ride.line} ${it.ride.stops.first().name}-${it.ride.stops.last().name} ${(it.boards / 60).toInt()}..${(it.leaves / 60).toInt()} ${it.ride.scheduled}" }
            Log.i("JasonShot", "timed: arrive ${way.seconds / 60} leave ${way.hold / 60} | $legs")
        }
        assertTrue("${found.first().seconds}", found.first().seconds in 55 * 60.0..80 * 60.0)
    }

    /** From near 모란 to 부산역 on a weekday morning: KTX, with the stations found on the real map. */
    @Test fun findsTheTrainToBusan() {
        val morning = java.time.LocalDateTime.of(2026, 12, 30, 8, 48)
        val found = Trains.journeys(context, 37.4340, 127.1300, 35.1151, 129.0414, morning)
        found.forEach { Log.i("JasonShot", "rail: ${railClock(it.leave)}-${railClock(it.arrive)} ${it.legs.joinToString(" / ", transform = ::railLine)}") }
        assertTrue("no train", found.isNotEmpty())
        assertTrue(found.first().legs.any { it.kind.startsWith("KTX") })
        assertTrue("${found.first().seconds}", found.first().seconds in 2.5 * 3600..5.0 * 3600)
    }

    /** The real file: stops around 강남 with numbers that leave them. */
    @Test fun findsBuses() {
        val bus = BusData.bus(context)!!
        Log.i("JasonShot", "bus: ${bus.stops.size} stops, ${bus.routes.size} routes")
        val near = bus.near(37.4979, 127.0276)
        assertTrue("no stops at 강남", near.isNotEmpty())
        val leaving = near.flatMap { bus.from(bus.stops[it].lat, bus.stops[it].lon) }
        Log.i("JasonShot", "bus at 강남: ${leaving.map { it.line }.distinct()}")
        assertTrue("no numbers at 강남", leaving.isNotEmpty())
        val ride = leaving.maxBy { it.count }
        val end = ride.stops[minOf(8, ride.count)]
        val start = ride.stops.first()
        assertTrue(bus.direct(start.lat, start.lon, end.lat, end.lon).isNotEmpty())
        val started = System.currentTimeMillis()
        val across = bus.journeys(37.4340, 127.1300, 37.5547, 126.9707)
        across.forEach { trip -> Log.i("JasonShot", "bus to 서울역: ${trip.seconds / 60} min ${trip.rides.joinToString { "${it.line} ${it.stops.first().name}-${it.stops.last().name}" }}") }
        Log.i("JasonShot", "bus search ${System.currentTimeMillis() - started} ms")
        assertTrue("no bus way to 서울역", across.isNotEmpty())
        val leg = across.first().rides.first()
        val began = System.currentTimeMillis()
        val road = Directions.router(context)!!.along(leg.stops)
        Log.i("JasonShot", "bus road: ${leg.stops.size} stops, ${road.size / 2} points, ${System.currentTimeMillis() - began} ms")
        assertTrue("the bus line does not follow roads", road.size / 2 > leg.stops.size)
    }

    @Test fun theMapDraws() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            for (i in 1..100) {
                scenario.onActivity { ready = it.ready }
                if (ready) break
                Thread.sleep(200)
            }
            assertTrue("style never loaded", ready)
            Thread.sleep(3000)
        }
    }
}
