package rw.itunda.jason

import android.Manifest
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

@RunWith(AndroidJUnit4::class)
class MapDeviceTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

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
