package rw.itunda.jason

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubwayTest {
    // Stations about 1.1 km apart: A B C D east to west, then E F north of C on another line.
    private fun at(name: String, north: Int, east: Int) = Stop(name, 37.0 + north * 0.01, 127.0 + east * 0.0125)

    private val a = at("가", 0, 0)
    private val b = at("나", 0, 1)
    private val c = at("다", 0, 2)
    private val d = at("라", 0, 3)
    private val e = at("마", 2, 2)
    private val subway = Subway(
        listOf(
            TransitLine("서울 지하철 2호선", "#00a84d", listOf(a, b, c, d)),
            TransitLine("서울 지하철 2호선", "#00a84d", listOf(a, c, d)), // a fast train that passes 나
            TransitLine("수도권 전철 4호선", "#00a5de", listOf(c, at("바", 1, 2), e)),
            TransitLine("부산 도시철도 1호선", "#f06a00", listOf(Stop("가", 35.0, 129.0), Stop("사", 35.01, 129.0))),
        ),
    )

    private fun go(from: Stop, to: Stop) = subway.route(from.lat, from.lon, to.lat, to.lon)

    @Test fun countsEveryStopAlongTheWay() {
        val ride = go(a, d)!!.rides.single()
        assertEquals("2호선", ride.line)
        assertEquals(listOf("가", "나", "다", "라"), ride.stops.map { it.name })
    }

    @Test fun changesLines() {
        val rides = go(a, e)!!.rides
        assertEquals(listOf("2호선", "4호선"), rides.map { it.line })
        assertEquals("다", rides[0].stops.last().name)
        assertEquals("마", rides[1].stops.last().name)
    }

    @Test fun thereIsNoTrainWhereThereAreNoStations() {
        assertNull(subway.route(a.lat, a.lon, 36.0, 128.0))
        assertNull(go(a, Stop("사", 35.01, 129.0)))
    }

    @Test fun namesLinesAsPeopleSayThem() {
        assertEquals("1호선", lineLabel("수도권 전철 1호선 경인·경원 계통"))
        assertEquals("부산 1호선", lineLabel("부산 도시철도 1호선"))
    }
}
