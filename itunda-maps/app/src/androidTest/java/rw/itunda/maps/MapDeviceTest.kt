package rw.itunda.maps

import android.Manifest
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MapDeviceTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** The real download, from the release, the way a phone does it. */
    @Before fun getTheMap() {
        // What a new phone shows before there is any map.
        if (MapStore.state(context) == MapStore.State.Missing) ActivityScenario.launch(MapActivity::class.java).use {
            Thread.sleep(3_000)
            shot("first-run")
        }
        val started = System.currentTimeMillis()
        while (!MapStore.ready(context)) {
            val state = MapStore.state(context)
            // The map may still be being published on the first ever run.
            if (state == MapStore.State.Missing || state == MapStore.State.Failed) {
                assertTrue("no room for the map", MapStore.download(context))
                Thread.sleep(10_000)
            }
            assertTrue("map download too slow: $state", System.currentTimeMillis() - started < 900_000)
            Thread.sleep(2_000)
        }
    }

    private fun shot(name: String) {
        Thread.sleep(3_000)
        val full = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        val small = Bitmap.createScaledBitmap(full, 420, full.height * 420 / full.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("MapsShot", "$name $i $part") }
    }

    @Test fun showsKigaliFindsAPlaceAndTheWayThere() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ready = it.ready }
            }
            assertTrue("map never drew", ready)
            scenario.onActivity { it.standingAt = -1.9441 to 30.0619 }
            shot("city")
            scenario.onActivity { it.move(-1.9700, 30.1000, 13.3) }
            shot("hills")
            scenario.onActivity { it.tabs.bar.getChildAt(0).performClick() }
            shot("nearby")
            scenario.onActivity { it.tabs.close() }
            scenario.onActivity { it.around(CATEGORIES.first { c -> c.english == "Food" }) }
            shot("food")
            var count = 0
            scenario.onActivity { count = it.nearby.count }
            assertTrue("no food in central Kigali", count > 0)
            scenario.onActivity { it.nearby.tall = true }
            shot("food-tall")

            scenario.onActivity { it.find.open("Search places in Rwanda", around = {}) {} }
            shot("search")
            scenario.onActivity { it.find.type("kimironko") }
            Thread.sleep(5_000)
            var answers = 0
            scenario.onActivity { answers = it.find.count }
            assertTrue("the search page listed nothing", answers > 0)
            shot("search-results")
            // Home set from the search page, under the pin, and then offered by name.
            context.getSharedPreferences("places", 0).edit().remove("saved").commit()
            scenario.onActivity { it.find.open("Search places in Rwanda", around = {}) {}; it.find.tapShortcut(0) }
            scenario.onActivity { assertTrue("Set home did not ask for a spot", it.chooser.shown); it.move(-1.9500, 30.0590, 17.0) }
            Thread.sleep(5_000)
            var stood = 0.0 to 0.0
            scenario.onActivity { it.chooser.under()!!.let { at -> stood = at.latitude to at.longitude }; it.chooser.choose() }
            val home = SavedPlaces.all(context).firstOrNull { it.tag == SavedPlaces.HOME }?.spot
            assertTrue("home was not saved where the pin stood: $home", home != null && PlaceSearch.meters(home.lat, home.lon, stood.first, stood.second) < 2)
            scenario.onActivity { it.find.open("Search places in Rwanda", around = {}) {} }
            shot("home-set")
            scenario.onActivity { it.find.close() }
            // The way people ask, on the real places.
            val asked = listOf("pharmacy kimironko", "banki i Remera", "kn 5 ave", "kimilonko", "BPR Kimironko")
            val answered = asked.associateWith { PlaceSearch.find(context, it, null).take(3).map { spot -> spot.name to spot.kind } }
            android.util.Log.i("itunda", "search: $answered")
            assertTrue("$answered", answered["pharmacy kimironko"]!!.firstOrNull()?.second == "pharmacy")
            assertTrue("$answered", answered["banki i Remera"]!!.firstOrNull()?.second in setOf("bank", "atm"))
            assertTrue("$answered", answered["kn 5 ave"]!!.firstOrNull()?.first == "KN 5 Avenue")
            assertTrue("$answered", answered["kimilonko"]!!.firstOrNull()?.first == "Kimironko")
            assertTrue("$answered", answered["BPR Kimironko"]!!.firstOrNull()?.first?.contains("BPR") == true)
            scenario.onActivity { it.find.type("pharmacy kimironko") }
            Thread.sleep(5_000)
            shot("search-kind")
            // The search key lays them all on the map; a card opened from the list gives the list back.
            scenario.onActivity { it.find.close(); it.find.open("Search places in Rwanda", around = {}, all = it::listedForTest) {}; it.find.type("pharmacy kimironko") }
            Thread.sleep(5_000)
            scenario.onActivity { it.find.enter() }
            Thread.sleep(3_000)
            var listed = 0
            scenario.onActivity { listed = it.nearby.count }
            assertTrue("the search key listed $listed places", listed > 1)
            shot("results-map")
            var framed = false
            var lens = ""
            scenario.onActivity {
                framed = it.map!!.projection.visibleRegion.latLngBounds.contains(org.maplibre.android.geometry.LatLng(-1.9426, 30.1382))
                lens = "${it.map!!.cameraPosition} view ${it.view.width}x${it.view.height} density ${it.resources.displayMetrics.density}"
            }
            android.util.Log.i("itunda", "camera: $lens")
            assertTrue("the map did not move to the results: $lens", framed)
            scenario.onActivity { it.nearby.offerForTest() }
            shot("search-here")
            scenario.onActivity { it.nearby.searchHere() }
            Thread.sleep(3_000)
            var here = 0
            scenario.onActivity { here = it.nearby.count }
            assertTrue("searching this area found nothing", here > 0)
            scenario.onActivity { it.tapFirstResultForTest() }
            Thread.sleep(3_000)
            var back = false
            scenario.onActivity { it.onBackPressed(); back = it.nearby.shown && !it.sheet.shown }
            assertTrue("closing the card did not bring the list back", back)
            scenario.onActivity { it.onBackPressed() }

            // Spoken names, on the real list of places.
            fun first(typed: String) = PlaceSearch.find(context, typed, -1.9441 to 30.0619).firstOrNull()?.name.orEmpty()
            mapOf("kwa rubangura" to "Rubangura", "kwa lando" to "Chez Lando", "peyaje" to "KN 3", "kwa kanti" to "Kandt", "kwa mutwe" to "Kwa mutwe",
                "umuhanda wo kwa makuza" to "KN 48", "diplomate" to "Serena").forEach { (typed, meant) ->
                assertTrue("$typed gave '${first(typed)}'", meant.lowercase() in first(typed).lowercase())
            }
            val found = PlaceSearch.find(context, "kimironko", -1.9441 to 30.0619)
            assertTrue("Kimironko not found", found.isNotEmpty())
            scenario.onActivity { it.select(found.first()) }
            shot("card")
            scenario.onActivity { it.directions(null, found.first()) }
            var ways = 0
            repeat(120) {
                Thread.sleep(500)
                scenario.onActivity { ways = it.routes.ways.size }
            }
            assertTrue("no way to Kimironko", ways > 0)
            shot("route")
            var crowded = true
            scenario.onActivity { crowded = it.routes.crowded }
            assertTrue("the route panel covers the ways of going", !crowded)
            var corners = 0
            scenario.onActivity { corners = it.routes.ways.values.sumOf { way -> way.turns.count { turn -> turn.by.isNotEmpty() } } }
            assertTrue("no corner was named after anything", corners > 0)
            var roundabouts = 0
            scenario.onActivity { roundabouts = it.routes.ways.values.sumOf { way -> way.turns.count { turn -> turn.exit > 0 } } }
            assertTrue("no roundabout on the way across Kigali", roundabouts > 0)
            scenario.onActivity { it.routes.stepsForTest() }
            shot("steps")
            scenario.onActivity { it.routes.turnForTest(1) }
            shot("corner")
            var direct = 0.0
            scenario.onActivity { direct = it.routes.ways.values.first().meters }
            val market = PlaceSearch.find(context, "Zinia Market", null).first()
            scenario.onActivity { it.routes.viaForTest(market) }
            Thread.sleep(8_000)
            var longer = 0.0
            scenario.onActivity { longer = it.routes.ways.values.firstOrNull()?.meters ?: 0.0 }
            assertTrue("a stop off the way did not lengthen it: $direct then $longer", longer > direct)
            shot("stop")
            scenario.onActivity { it.routes.close() }
            val street = PlaceSearch.find(context, "KN 4 Ave", -1.9441 to 30.0619)
            assertTrue("streets are not searchable", street.any { it.kind == "street" })
            assertTrue("villages are not searchable", PlaceSearch.find(context, "Gihanga", null).any { it.kind == "umudugudu" })
            assertTrue("no added places on the phone", MapStore.more(context).length() > 100_000)
            val bus = MapStore.bus(context)!!
            assertTrue("no bus lines", bus.lines.size > 30)
            // The two ends of a real line, so that there is certainly a bus between them.
            val line = bus.lines.maxBy { it.stops.size }
            val start = bus.stops[line.stops.first()]
            val end = bus.stops[line.stops.last()]
            assertTrue("no bus trip", bus.trips(start.lat, start.lon, end.lat, end.lon).isNotEmpty())
            scenario.onActivity { it.directions(Spot(start.name, "", "bus_stop", start.lat, start.lon), Spot(end.name, "", "bus_stop", end.lat, end.lon)) }
            scenario.onActivity { it.routes.busForTest() }
            shot("bus")
            scenario.onActivity { it.routes.close() }
            scenario.onActivity { it.move(-1.9500, 30.0590, 16.2) }
            shot("street")
            scenario.onActivity { it.select(found.first()) }

            scenario.onActivity { it.navigator.pretending = true; it.guide(found.first(), By.Moto) }
            scenario.onActivity {
                it.navigator.at(android.location.Location("test").apply { latitude = -1.9441; longitude = 30.0619; accuracy = 5f })
            }
            Thread.sleep(8_000)
            shot("guide")
            // Driving up to a reported camera, too fast.
            val roads = MapStore.router(context)!!
            val cameras = Cameras.load(context)
            assertTrue("no cameras on the phone", cameras.size > 50)
            val drive = cameras.filter { it.limit > 0 && PlaceSearch.meters(it.lat, it.lon, -1.9441, 30.0619) in 2_000.0..9_000.0 }
                .asSequence().mapNotNull { camera ->
                    val way = roads.route(-1.9441, 30.0619, camera.lat, camera.lon, By.Drive) ?: return@mapNotNull null
                    Cameras.along(listOf(camera), way.line).firstOrNull()?.let { camera to way }
                }.first()
            val (camera, way) = drive
            var i = way.line.size / 2 - 1
            while (i > 0 && PlaceSearch.meters(way.line[i * 2], way.line[i * 2 + 1], camera.lat, camera.lon) < 180) i--
            scenario.onActivity { it.navigator.stop(); it.guide(Spot("Camera test", "", "pin", camera.lat, camera.lon), By.Drive) }
            fun there(lat: Double, lon: Double) = scenario.onActivity {
                it.navigator.at(android.location.Location("test").apply { latitude = lat; longitude = lon; accuracy = 5f; speed = 20f })
            }
            there(-1.9441, 30.0619)
            Thread.sleep(8_000)
            there(way.line[i * 2], way.line[i * 2 + 1])
            Thread.sleep(3_000)
            var warning = ""
            scenario.onActivity { warning = it.navigator.cameraWarning }
            shot("camera")
            assertTrue("no warning before a camera: $warning", warning.isNotEmpty())
            scenario.onActivity { it.navigator.stop(); it.move(-2.0300, 30.1500, 15.3) }
            var top = -1.0
            scenario.onActivity { top = it.cameraTopForTest() }
            assertEquals("the map stayed off centre after guidance", 0.0, top, 0.0)
            shot("village-light")
            // Homes out in the country, to see that houses are drawn there too.
            scenario.onActivity { it.move(-2.5920, 29.7300, 16.5) }
            shot("rural")
            val musanze = PlaceSearch.find(context, "Musanze", null).first()
            scenario.onActivity { it.directions(Spot("Kigali", "", "city", -1.9441, 30.0619), musanze) }
            scenario.onActivity { it.routes.busForTest() }
            Thread.sleep(10_000)
            shot("intercity")
            assertEquals(true, PlaceSearch.terminals(context).any { it.name.contains("Nyabugogo", ignoreCase = true) })
            scenario.onActivity { it.routes.close() }
            // Pressing the map says which village it is, and draws that village.
            scenario.onActivity { it.pinned(-1.9500, 30.0590) }
            Thread.sleep(5_000)
            var edges = 0
            scenario.onActivity { edges = it.border.size }
            assertTrue("a pressed point got no village outline", edges > 0)
            shot("address")
            // Where one is, offered for sending: the address and code of the spot stood on.
            scenario.onActivity { if (it.sheet.shown) it.onBackPressed(); it.whereAmIForTest() }
            Thread.sleep(2_000)
            shot("where-am-i")
            var offered = false
            scenario.onActivity { offered = it.sendMineForTest() }
            assertTrue("going to where one is offered nothing to send", offered)
            Thread.sleep(5_000)
            var carded = false
            scenario.onActivity { carded = it.sheet.shown }
            assertTrue("no card for where one stands", carded)
            shot("my-card")
            // A friend's location arriving from another app, then the same spot fine-tuned under the pin.
            val sent = android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_TEXT, "Come over: ${PlusCode.of(-1.9500, 30.0590)}")
            scenario.onActivity { it.open(sent) }
            Thread.sleep(5_000)
            shot("shared")
            // The card does not lie over the place it is about.
            var heights = 0f to 0
            scenario.onActivity { heights = it.pinAndCardForTest() }
            assertTrue("the pin at ${heights.first} is under the card at ${heights.second}", heights.first < heights.second)
            var shownCard = false
            scenario.onActivity { shownCard = it.sheet.shown; it.sheet.hide(); it.chooser.open {}; it.move(-1.9500, 30.0590, 17.5) }
            assertTrue("a shared house code opened nothing", shownCard)
            Thread.sleep(5_000)
            var under = ""
            scenario.onActivity { under = it.chooser.says }
            shot("choose")
            assertTrue("no address under the pin: $under", under.contains("village"))
            scenario.onActivity { it.chooser.close() }
            // With the camera left padded, as after a way is fitted, the pin still chooses what it stands on.
            var apart = 0.0
            var lifted = 0.0
            scenario.onActivity { it.padForTest(500) }
            Thread.sleep(2_000)
            scenario.onActivity { it.chooser.open {} }
            scenario.onActivity {
                val under = it.chooser.under()!!
                val (middle, target) = it.middleAndTargetForTest()
                apart = under.distanceTo(middle)
                lifted = under.distanceTo(target)
                it.chooser.close()
            }
            assertTrue("the chooser read $apart m from the middle of the screen", apart < 1.0)
            assertTrue("the padding did not move the camera's target, so nothing was tested", lifted > 10.0)
            val address = fullAddress(context, -1.9500, 30.0590)
            assertTrue("no road in the address: $address", address.indexOf(" village") > 2)
            val typed = PlaceSearch.find(context, "Inyarurembo Kiyovu", null)
            assertTrue("an address typed did not find its village", typed.any { it.kind == "umudugudu" })
            // The way ends at the door itself, not at a junction near it.
            val there = MapStore.router(context)!!.route(-1.9441, 30.0619, -1.9500, 30.0590, By.Moto)!!
            val last = there.line.size
            assertTrue(PlaceSearch.meters(there.line[last - 2], there.line[last - 1], -1.9500, 30.0590) <= 6.0)
            // The plot under that point, then the same plot by its number. The registry may not answer a test
            // machine, so what it said is photographed rather than demanded.
            val plot = runCatching { Parcels.at(context, -1.9500, 30.0590) }
            val words = plot.fold({ it?.upi ?: "none here" }, { "failed: $it" })
            scenario.onActivity { it.select(Spot("Registry said: $words", "", "pin", -1.9500, 30.0590)) }
            Thread.sleep(3_000)
            shot("registry")
            plot.getOrNull()?.let {
                val again = PlaceSearch.find(context, it.upi, null)
                assertEquals("the plot was not found again by its number", 1, again.size)
                scenario.onActivity { activity -> activity.select(again.first()) }
                Thread.sleep(5_000)
                shot("plot")
            }
            val district = PlaceSearch.find(context, "Gasabo", null).first { it.kind == "district" }
            scenario.onActivity { it.select(district) }
            Thread.sleep(5_000)
            scenario.onActivity { edges = it.border.size }
            assertTrue("a district got no outline", edges > 0)
            shot("district")
            scenario.onActivity { it.sheet.hide() }
            // By hand, as someone would: the Map tab, then its satellite row.
            scenario.onActivity { it.tabs.bar.getChildAt(2).performClick() }
            shot("saved")
            scenario.onActivity { it.tabs.bar.getChildAt(3).performClick() }
            shot("settings")
            var tapped = false
            scenario.onActivity { activity ->
                val rows = (0 until activity.tabs.panel.childCount).map { activity.tabs.panel.getChildAt(it) }
                tapped = rows.filterIsInstance<TextView>().firstOrNull { it.text.contains("Satellite view") }?.performClick() == true
            }
            assertTrue("no satellite row to tap", tapped)
            var waited = 0
            while (!Satellite.here(context) && waited++ < 240) { Satellite.progress(context); Thread.sleep(1_000) }
            assertTrue("the satellite picture never arrived", Satellite.here(context))
            scenario.recreate()
            Thread.sleep(6_000)
            scenario.onActivity { it.move(-1.9500, 30.0590, 14.5) }
            shot("satellite")
            Satellite.show(context, false)
            scenario.recreate()
            Thread.sleep(6_000)
            val matched = Photos.all(context).mapNotNull { photo ->
                PlaceSearch.find(context, photo.name, null).firstOrNull { shows(photo, it.name, it.lat, it.lon) }
            }
            Log.i("MapsShot", "PHOTOS MATCHED ${matched.size} of ${Photos.all(context).size}")
            assertTrue("no photo belongs to any place", matched.isNotEmpty())
            val seen = matched.firstOrNull { it.name.contains("Memorial") || it.name.contains("Convention") } ?: matched.first()
            scenario.onActivity { it.move(seen.lat, seen.lon, 15.5); it.sheet.show(seen, null) }
            shot("photo")
            scenario.onActivity { it.sheet.hide() }
            scenario.onActivity { it.getSharedPreferences("map", 0).edit().putBoolean("dark", true).commit() }
            scenario.recreate()
            var dark = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { dark = it.ready }
            }
            assertTrue("dark map never drew", dark)
            scenario.onActivity { it.move(-1.9500, 30.0590, 15.3) }
            shot("city-dark")
            scenario.onActivity { it.move(-2.0300, 30.1500, 15.3) }
            shot("village-dark")
            scenario.onActivity { it.tabs.bar.getChildAt(3).performClick() }
            shot("settings-dark")
            context.getSharedPreferences("map", 0).edit().remove("dark").commit()
        }
    }

    private fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use {
        java.io.FileInputStream(it.fileDescriptor).readBytes().decodeToString()
    }

    /** The phone's own location service, fed a made-up satellite position: what ◎ does outside a test's shortcut. */
    @Test fun findsWhereThePhoneIsAndOffersToSendIt() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION").forEach { automation.grantRuntimePermission(context.packageName, "android.permission.$it") }
        shell("appops set com.android.shell android:mock_location allow")
        val sources = listOf("gps", "network", "fused")
        sources.forEach { shell("cmd location providers add-test-provider $it") }
        try {
            // Only the satellites answer, so that the emulator's own idea of where it is stays out of it.
            sources.forEach { shell("cmd location providers set-test-provider-enabled $it ${it == "gps"}") }
            fun fix() = shell("cmd location providers set-test-provider-location gps --location -1.9500,30.0590 --accuracy 12")
            ActivityScenario.launch(MapActivity::class.java).use { scenario ->
                var ready = false
                repeat(60) {
                    Thread.sleep(500)
                    scenario.onActivity { ready = it.ready }
                }
                assertTrue("map never drew", ready)
                scenario.onActivity { it.toMe() }
                repeat(5) {
                    Thread.sleep(1_000)
                    fix()
                }
                var words = ""
                var apart = 1e9
                scenario.onActivity {
                    words = if (it.mine.view.isShown) it.mine.view.text.toString() else ""
                    val at = it.map!!.cameraPosition.target!!
                    apart = PlaceSearch.meters(at.latitude, at.longitude, -1.9500, 30.0590)
                }
                shot("located")
                assertTrue("sending was not offered with how sure it is: '$words'", "±12 m" in words)
                assertTrue("the map went $apart m away from where the phone is", apart < 30)
            }
        } finally {
            sources.forEach { shell("cmd location providers remove-test-provider $it") }
        }
    }

    /** A house away from any road: the way there must say so and show the walk, not stop at the roadside. */
    @Test fun leadsOnFootToAPlaceOffTheRoad() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ready = it.ready }
            }
            assertTrue("map never drew", ready)
            val router = MapStore.router(context)!!
            val from = -1.9500 to 30.0590
            // The first spot on the hillsides west of town that is well away from every road.
            val house = (0 until 400).asSequence().map { -1.955 - (it / 20) * 0.002 to 30.015 - (it % 20) * 0.002 }
                .firstOrNull { (lat, lon) -> (router.route(from.first, from.second, lat, lon, By.Moto)?.onFoot ?: 0.0) in 120.0..400.0 }
            assertNotNull("no spot off the road found", house)
            scenario.onActivity {
                it.standingAt = from
                it.directions(null, Spot("Home", "", "pin", house!!.first, house.second))
            }
            var ways = 0
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ways = it.routes.ways.size }
            }
            assertTrue("no way to the house", ways > 0)
            // The house near the top of the strip of map left between the two panels, so that the walk to it shows.
            scenario.onActivity { it.move(house!!.first - 0.0016, house.second + 0.0004, 15.5) }
            shot("on-foot")
        }
    }

    /** Turned by two fingers, the map shows where north is; a tap on the needle turns it back. */
    @Test fun turnsBackNorthUpFromTheCompass() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ready = it.ready }
            }
            assertTrue("map never drew", ready)
            var shown = false
            var scale = ""
            scenario.onActivity {
                it.move(-1.9500, 30.0590, 16.0)
                assertTrue("turning with two fingers is off", it.map!!.uiSettings.isRotateGesturesEnabled)
                it.map!!.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.bearingTo(70.0))
            }
            Thread.sleep(1_500)
            scenario.onActivity {
                shown = it.tools.compass.isShown
                scale = it.tools.scale.words
            }
            shot("turned")
            assertTrue("no compass on a turned map", shown)
            assertTrue("no scale: '$scale'", scale.endsWith(" m"))
            scenario.onActivity { it.tools.compass.performClick() }
            Thread.sleep(1_500)
            var bearing = 1.0
            scenario.onActivity {
                bearing = it.map!!.cameraPosition.bearing
                shown = it.tools.compass.isShown
            }
            assertTrue("still turned by $bearing", bearing < 0.5 || bearing > 359.5)
            assertTrue("compass stayed", !shown)
        }
    }
}

