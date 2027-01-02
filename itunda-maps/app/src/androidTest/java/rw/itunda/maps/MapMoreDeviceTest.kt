package rw.itunda.maps

import android.Manifest
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The later things: finding the phone, the walk to a door, the compass and the likely journeys. */
@RunWith(AndroidJUnit4::class)
class MapMoreDeviceTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun getTheMap() = downloaded(context)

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

    private fun saying(view: android.view.View, words: String): android.widget.TextView? = when {
        view is android.widget.TextView && view.isShown && words in view.text -> view
        view is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { saying(view.getChildAt(it), words) }
        else -> null
    }

    /** A business has a full address like a dropped pin, and what is copied from it leads search back there. */
    @Test fun copiesAPlacesAddressThatSearchThenFinds() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ready = it.ready }
            }
            assertTrue("map never drew", ready)
            val house = PlaceSearch.find(context, "136 KG 7 Avenue").first()
            val shop = Spot("A shop", "", "cafe", house.lat, house.lon, street = "KG 7 Avenue")
            scenario.onActivity { it.move(shop.lat, shop.lon, 17.0); it.sheet.show(shop, null) }
            var asked = false
            repeat(40) {
                Thread.sleep(500)
                if (!asked) scenario.onActivity { asked = saying(it.sheet.view, "Copy")?.performClick() == true }
            }
            assertTrue("no address to copy on a shop's card", asked)
            var copy = ""
            scenario.onActivity {
                copy = it.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
            }
            shot("shop-address")
            assertTrue("no district in '$copy'", "district" in copy)
            val back = PlaceSearch.find(context, copy).firstOrNull()
            assertNotNull("search did not find what was copied: $copy", back)
            assertTrue("found somewhere else for $copy", PlaceSearch.meters(back!!.lat, back.lon, house.lat, house.lon) < 100)
        }
    }

    /** Rows are tapped by exactly what they say, waiting for each step to be read. */
    private fun choose(scenario: ActivityScenario<MapActivity>, words: String) {
        var tapped = false
        repeat(40) {
            if (tapped) return
            Thread.sleep(500)
            scenario.onActivity { tapped = row(it.window.decorView, words)?.performClick() == true }
        }
        assertTrue("nothing to tap saying '$words'", tapped)
    }

    private fun row(view: android.view.View, words: String): android.view.View? = when {
        view is TextView && view.isShown && view.text.toString().trim() == words ->
            generateSequence(view as android.view.View?) { it.parent as? android.view.View }.firstOrNull { it.hasOnClickListeners() }
        view is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { row(view.getChildAt(it), words) }
        else -> null
    }

    private fun box(view: android.view.View): android.view.View? = when {
        view is android.widget.EditText && view.hint?.startsWith("Search places") == true && view.isShown -> view
        view is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { box(view.getChildAt(it)) }
        else -> null
    }

    /** A home is found by choosing its district, sector, cell and village, with nothing typed. */
    @Test fun findsAVillageByChoosingWhatItBelongsTo() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ready = it.ready }
            }
            assertTrue("map never drew", ready)
            // The box under the map is a hint, not words: it is found by that and tapped as a person would.
            scenario.onActivity { box(it.window.decorView)!!.performClick() }
            for (words in listOf("Find by district and village", "Kigali City", "Gasabo", "Kacyiru", "Kamatamu")) {
                choose(scenario, words)
            }
            Thread.sleep(1_000)
            shot("browse")
            choose(scenario, "Kamuhire")
            Thread.sleep(3_000)
            shot("browsed-village")
            var said = false
            scenario.onActivity { said = it.sheet.shown && saying(it.sheet.view, "Kamatamu") != null }
            assertTrue("the chosen village has no card", said)
        }
    }

    /** Home and the last journey are a tap away on the directions screen before anything is typed. */
    @Test fun offersHomeAndTheLastJourneyBeforeAnythingIsTyped() {
        val home = Spot("Our house", "", "pin", -1.9550, 30.0640)
        val shop = Spot("The corner shop", "", "pin", -1.9440, 30.0620)
        RecentRoutes.forget(context)
        val had = SavedPlaces.HOME in SavedPlaces.tags(context, home)
        if (!had) SavedPlaces.toggle(context, SavedPlaces.HOME, home)
        try {
            ActivityScenario.launch(MapActivity::class.java).use { scenario ->
                var ready = false
                repeat(60) {
                    Thread.sleep(500)
                    scenario.onActivity { ready = it.ready }
                }
                assertTrue("map never drew", ready)
                fun found() {
                    var ways = 0
                    repeat(60) {
                        Thread.sleep(500)
                        scenario.onActivity { ways = it.routes.ways.size }
                        if (ways > 0) return
                    }
                    throw AssertionError("no way found")
                }
                scenario.onActivity { it.standingAt = -1.9500 to 30.0590; it.directions(null, shop) }
                found()
                scenario.onActivity { it.directions(null, null) }
                Thread.sleep(1_000)
                shot("starts")
                scenario.onActivity {
                    assertNotNull("home is not offered", saying(it.window.decorView, "Our house"))
                    val past = saying(it.window.decorView, "The corner shop")
                    assertNotNull("the last journey is not offered", past)
                    past!!.performClick()
                }
                found()
            }
        } finally {
            if (!had) SavedPlaces.toggle(context, SavedPlaces.HOME, home)
            RecentRoutes.forget(context)
        }
    }

    /** A house saved under one's own name is found by typing it, even though no map knows it. */
    @Test fun findsASavedHouseByTheNameOneGaveIt() {
        val pin = Spot("Dropped pin", "", "pin", -1.9561, 30.0655)
        if (SavedPlaces.STAR !in SavedPlaces.tags(context, pin)) SavedPlaces.toggle(context, SavedPlaces.STAR, pin)
        try {
            SavedPlaces.rename(context, pin, "Mama's house")
            val first = PlaceSearch.find(context, "mamas hou").first()
            assertEquals("Mama's house", first.name)
            assertEquals(pin.lat, first.lat, 1e-9)
            // Still the same saved place under either name, and a second tag keeps the name.
            assertTrue(SavedPlaces.STAR in SavedPlaces.tags(context, first) && SavedPlaces.STAR in SavedPlaces.tags(context, pin))
            ActivityScenario.launch(MapActivity::class.java).use { scenario ->
                var ready = false
                repeat(60) {
                    Thread.sleep(500)
                    scenario.onActivity { ready = it.ready }
                }
                assertTrue("map never drew", ready)
                scenario.onActivity { it.select(first) }
                Thread.sleep(1_500)
                shot("named")
                scenario.onActivity { assertNotNull("no way to rename it", saying(it.window.decorView, "Rename")) }
            }
        } finally {
            if (SavedPlaces.STAR in SavedPlaces.tags(context, pin)) SavedPlaces.toggle(context, SavedPlaces.STAR, pin)
        }
        assertTrue(PlaceSearch.find(context, "mamas hou").none { it.name == "Mama's house" })
    }

    /** A house number, real or itunda's own estimate, typed with its street or village. */
    @Test fun findsAHouseByItsNumber() {
        ActivityScenario.launch(MapActivity::class.java).use { scenario ->
            var ready = false
            repeat(60) {
                Thread.sleep(500)
                scenario.onActivity { ready = it.ready }
            }
            assertTrue("map never drew", ready)
            val mapped = PlaceSearch.find(context, "13 KN 27 Street")
            assertTrue("a mapped number was not found", mapped.isNotEmpty() && mapped.none { "itunda" in it.street })
            val village = PlaceSearch.find(context, "438 Nyiraruhengeri")
            assertTrue("no village number found: $village", village.any { "itunda estimate" in Address.line(context, it).orEmpty() })
            // The map reads back what it writes, and a sector after an address does not lose it.
            for (pasted in listOf("No. 438, Nyiraruhengeri village, Cyuve", "136 KG 7 Avenue, Kacyiru", "136 KG 7 Avenue Kacyiru Gasabo")) {
                assertTrue("not found: $pasted", PlaceSearch.find(context, pasted).isNotEmpty())
            }
            val street = PlaceSearch.find(context, "136 KG 7 Avenue")
            assertTrue("no street number found: $street", street.isNotEmpty())
            scenario.onActivity { it.select(street.first()) }
            shot("house-number")
            // Close up, the buildings carry their numbers.
            scenario.onActivity { it.sheet.hide(); it.move(street.first().lat, street.first().lon, 18.0) }
            var written = 0
            repeat(30) {
                Thread.sleep(500)
                written = NumberLabels.drawn
            }
            shot("numbers")
            assertTrue("no house number written on the map", written > 0)
            scenario.onActivity { it.select(village.first()) }
            shot("village-number")
        }
    }

    /** Plot lines come from the government's server, so this says nothing when that cannot be reached. */
    @Test fun drawsPlotLinesWhenSwitchedOn() {
        val reachable = runCatching { Parcels.within(context, -1.9446, 30.0900, -1.9436, 30.0912).second }
        assumeTrue("land registry not reachable: ${reachable.exceptionOrNull()}", reachable.isSuccess)
        assertTrue("no plot in a built-up block", reachable.getOrThrow() > 0)
        PlotLines.show(context, true)
        try {
            ActivityScenario.launch(MapActivity::class.java).use { scenario ->
                var ready = false
                repeat(60) {
                    Thread.sleep(500)
                    scenario.onActivity { ready = it.ready }
                }
                assertTrue("map never drew", ready)
                val house = PlaceSearch.find(context, "136 KG 7 Avenue").first()
                scenario.onActivity { it.select(house) }
                var count = 0
                repeat(60) {
                    Thread.sleep(500)
                    count = PlotLines.drawn
                }
                assertTrue("no plot lines drawn", count > 0)
                shot("plot-lines")
            }
        } finally {
            PlotLines.show(context, false)
        }
    }

    /** The newer screens as someone sees them who reads Kinyarwanda and keeps a dark phone. */
    @Test fun readsInKinyarwandaInTheDark() {
        val prefs = context.getSharedPreferences("map", 0)
        prefs.edit().putBoolean("dark", true).putBoolean("rw", true).commit()
        try {
            ActivityScenario.launch(MapActivity::class.java).use { scenario ->
                var ready = false
                repeat(60) {
                    Thread.sleep(500)
                    scenario.onActivity { ready = it.ready }
                }
                assertTrue("map never drew", ready)
                scenario.onActivity { assertTrue("no Nearby tab in Kinyarwanda", press(it.window.decorView, "Hafi")) }
                shot("rw-nearby")
                scenario.onActivity { press(it.window.decorView, "Hafi") }
                var fares: FareScreen? = null
                scenario.onActivity { fares = FareScreen(it, "Huye").apply { show() } }
                shot("rw-fares")
                scenario.onActivity { fares?.close() }
                val bus = MapStore.bus(context)!!
                val line = bus.lines.maxBy { it.stops.size }
                val stop = bus.stops[line.stops.first()]
                scenario.onActivity { it.select(Spot(stop.name, "", "bus_stop", stop.lat, stop.lon)) }
                Thread.sleep(6_000)
                shot("rw-stop")
                scenario.onActivity { assertTrue("the stop's card has no ${line.number}", press(it.window.decorView, line.number)) }
                Thread.sleep(8_000)
                shot("rw-line")
                val musanze = PlaceSearch.find(context, "Musanze", null).first()
                scenario.onActivity { it.directions(Spot("Kigali", "", "city", -1.9441, 30.0619), musanze) }
                scenario.onActivity { it.routes.busForTest() }
                Thread.sleep(10_000)
                shot("rw-intercity")
            }
        } finally {
            prefs.edit().remove("dark").remove("rw").commit()
        }
    }
}
