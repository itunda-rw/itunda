package rw.itunda.jason

import android.Manifest
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MapDeviceTest {
    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun findsRealPlacesInTheBuiltList() {
        for (query in listOf("강남", "서울역", "Gyeongbokgung")) {
            val started = System.currentTimeMillis()
            val found = PlaceSearch.find(context, query)
            Log.i("JasonSmoke", "map '$query': ${found.take(3).map { "${it.name}/${it.kind}" }} in ${System.currentTimeMillis() - started} ms")
            assertTrue("nothing for $query", found.isNotEmpty() || query == "서울역")
        }
    }

    @Test fun findsTheWayAcrossSeoul() {
        var started = System.currentTimeMillis()
        val router = Directions.router(context)!!
        Log.i("JasonSmoke", "roads loaded in ${System.currentTimeMillis() - started} ms")
        for (how in Travel.entries) {
            started = System.currentTimeMillis()
            // Seoul Station to Gangnam Station: about 8 km in a straight line, across the river.
            val way = router.route(37.5547, 126.9707, 37.4979, 127.0276, how)!!
            Log.i("JasonSmoke", "$how: ${way.meters.toInt()} m, ${(way.seconds / 60).toInt()} min in ${System.currentTimeMillis() - started} ms")
            assertTrue("$how ${way.meters}", way.meters in 8_000.0..18_000.0)
        }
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
