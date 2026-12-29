package rw.itunda.jason

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The answers here are made to the services' published field names; no key of ours calls them. */
@RunWith(AndroidJUnit4::class)
class LiveTest {
    @Test fun picksTheStopOfTheSameName() {
        val body = """{"response":{"msgBody":{"busStationList":[
            {"stationId":1,"stationName":"다른곳","distance":10},{"stationId":2,"stationName":"모란역","distance":40},
            {"stationId":3,"stationName":"모란역","distance":300}]}}}"""
        assertEquals("2", Live.stationId(body, "모란역"))
        assertNull(Live.stationId("""{"response":{"msgBody":{}}}""", "모란역"))
    }

    @Test fun readsBusesSoonestFirst() {
        val board = Live.busBoard(
            """{"response":{"msgBody":{"busArrivalList":[
            {"routeName":341,"predictTime1":9,"locationNo1":5,"predictTime2":"","locationNo2":""},
            {"routeName":"9408","predictTime1":2,"locationNo1":1},{"routeName":"없음","predictTime1":""}]}}}""",
        )
        assertEquals(listOf("9408", "341"), board.arrivals.map { it.name })
        assertEquals("9분 (5번째 전)", board.arrivals[1].words)
        assertEquals(BAD_KEY, Live.busBoard("Unauthorized").trouble)
    }

    @Test fun readsTrainsAndSaysWhyThereAreNone() {
        val board = Live.trainBoard("""{"realtimeArrivalList":[{"trainLineNm":"성수행 - 역삼방면","arvlMsg2":"전역 도착"}]}""")
        assertEquals("전역 도착", board.arrivals.single().words)
        assertEquals(BAD_KEY, Live.trainBoard("""{"status":500,"code":"INFO-100","message":"x"}""").trouble)
        assertTrue(Live.trainBoard("""{"status":500,"code":"INFO-200","message":"x"}""").trouble!!.contains("없는"))
    }

    /** Seoul publishes a "sample" key that answers for 서울 only: a look at the real shape, when it can be reached. */
    @Test fun printsWhatSeoulReallySends() {
        val body = runCatching {
            URL("http://swopenapi.seoul.go.kr/api/subway/sample/json/realtimeStationArrival/0/5/%EC%84%9C%EC%9A%B8").readText()
        }.getOrElse { "unreachable: $it" }
        Log.i("JasonShot", "seoul: ${body.take(700)}")
        if (body.startsWith("{")) Log.i("JasonShot", "seoul board: ${Live.trainBoard(body)}")
    }

    @Test fun keysStayPut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Live.keep(context, "seoul", " abc ")
        assertEquals("abc", Live.key(context, "seoul"))
        Live.keep(context, "seoul", "")
        assertEquals("a%2Bb", Live.encoded("a%2Bb"))
        assertEquals("a%2Bb", Live.encoded("a+b"))
    }
}
