package rw.itunda.jason

import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArriveByTest {
    private val now = LocalDateTime.of(2026, 12, 31, 9, 0)

    @Test fun understandsWhenTheyNeedToBeThere() {
        val three = RouteAsk("서울역", arrive = LocalTime.of(15, 0))
        assertEquals(three, routeAsk("3시까지 서울역 가려면 언제 나가?"))
        assertEquals(three, routeAsk("3시까지 서울역에 가려면 언제 나가야 해?"))
        assertEquals(three, routeAsk("서울역에 3시까지 가려면 몇 시에 출발해야 해"))
        assertEquals(three, routeAsk("3시까지 서울역 가야 하는데 언제 나가"))
        assertEquals(three, routeAsk("오후 3시까지 서울역 도착하려면?"))
        assertEquals(RouteAsk("부산역", arrive = LocalTime.of(9, 30), day = 1), routeAsk("내일 오전 9시 반까지 부산역 가려면 언제 출발해?"))
        assertEquals(RouteAsk("부산역", "서울역", arrive = LocalTime.of(15, 0), day = 1), routeAsk("서울역에서 부산역까지 내일 3시까지 가려면"))
        assertEquals(three.copy(to = "seoul station"), routeAsk("when should i leave to get to seoul station by 3pm?")?.let { it.copy(to = it.to.lowercase()) })
        assertEquals(1, routeAsk("What time do I need to leave for Gangnam by 9 am tomorrow?")?.day)
        assertEquals(null, routeAsk("3시까지 서울역 가야 해")?.takeIf { it.arrive == null })
        assertEquals(null, routeAsk("3시에 회의 있어"))
    }

    @Test fun takesTheNextTimeTheClockShowsIt() {
        assertEquals(now.withHour(15), arrivalTime(LocalTime.of(15, 0), null, now))
        assertEquals(now.plusDays(1).withHour(8), arrivalTime(LocalTime.of(8, 0), null, now))
        assertEquals(now.plusDays(1).withHour(15), arrivalTime(LocalTime.of(15, 0), 1, now))
    }

    @Test fun saysEachWayWithItsTimes() {
        val by = now.withHour(15)
        val said = arrivalWords("서울역", by, now, listOf(Option("지하철", by.minusMinutes(64), by.minusMinutes(1), "수인·분당선 → 4호선")), true)
        assertEquals("오늘 15:00까지 서울역에 가려면:\n지하철 13:56 출발 → 14:59 도착 (수인·분당선 → 4호선)\n딱 맞춘 시간이니까 조금 일찍 나가.", said)
        assertTrue(arrivalWords("서울역", by, now, emptyList(), false).startsWith("I can't get you"))
    }

    @Test fun offersACallALittleBeforeItIsTimeToGo() {
        val subway = Option("지하철", now.withHour(13).withMinute(56), now.withHour(14).withMinute(59))
        val call = leaveCall("서울역", listOf(subway), now, true)!!
        assertEquals(now.withHour(13).withMinute(46), call.at)
        assertEquals("지하철로 갈 거면 13:56에 나가면 돼. 13:46에 전화해서 알려줄까?", call.question(true))
        // Too close for a warning: ring when it is time.
        assertEquals(subway.leave, leaveCall("서울역", listOf(subway), subway.leave.minusMinutes(5), true)!!.at)
        assertEquals(null, leaveCall("서울역", listOf(subway), subway.leave, true))
        assertEquals(null, leaveCall("서울역", emptyList(), now, true))
    }
}
