package rw.itunda.jason

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteTest {
    private class Edge(val a: Int, val b: Int, val meters: Float, val kmh: Int, val flags: Int)

    private fun router(nodes: List<Pair<Int, Int>>, edges: List<Edge>): Router {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).run {
            writeBytes("JRD1")
            writeInt(nodes.size)
            writeInt(edges.size)
            nodes.forEach { writeInt(it.first); writeInt(it.second); writeByte(3) }
            edges.forEach { writeInt(it.a); writeInt(it.b); writeFloat(it.meters); writeByte(it.kmh); writeByte(it.flags); writeShort(0) }
        }
        return Router(bytes.toByteArray())
    }

    // Three junctions in a row, about 88 m apart. The first stretch is one way for cars, with a long way back round.
    private val town = router(
        listOf(37_500000 to 127_000000, 37_500000 to 127_001000, 37_500000 to 127_002000, 37_501000 to 127_000500),
        listOf(Edge(0, 1, 90f, 20, 3), Edge(1, 2, 90f, 20, 7), Edge(1, 3, 130f, 20, 7), Edge(3, 0, 130f, 20, 3)),
    )

    private fun go(from: Double, to: Double, how: Travel) = town.route(37.5, from, 37.5, to, how)

    @Test fun walkingGoesStraight() {
        val way = go(127.002, 127.0, Travel.Walk)!!
        assertEquals(180.0, way.meters, 0.1)
        assertEquals(144.0, way.seconds, 0.1)
        assertEquals(127.002, way.line[1], 1e-6)
        assertEquals(127.0, way.line.last(), 1e-6)
    }

    @Test fun carsKeepToOneWayStreets() {
        assertEquals(180.0, go(127.0, 127.002, Travel.Drive)!!.meters, 0.1)
        assertEquals(350.0, go(127.002, 127.0, Travel.Drive)!!.meters, 0.1)
    }

    @Test fun offTheMapIsNoRoute() {
        assertNull(go(127.0, 127.1, Travel.Walk))
    }

    @Test fun understandsHowLongAndTheWay() {
        assertEquals(RouteAsk("강남역"), routeAsk("강남역까지 얼마나 걸려?"))
        assertEquals(RouteAsk("강남역", "서울역", mode = Travel.Walk), routeAsk("서울역에서 강남역까지 걸어서 몇 분 걸려"))
        assertEquals(RouteAsk("시청", show = true), routeAsk("시청 가는 길 알려줘"))
        assertEquals(RouteAsk("City Hall", "Seoul Station", show = true), routeAsk("Directions to City Hall from Seoul Station"))
        assertEquals(RouteAsk("Gangnam Station", mode = Travel.Walk), routeAsk("How long does it take to walk to Gangnam Station?"))
        assertNull(routeAsk("치과까지 40분 걸려"))
        assertNull(routeAsk("오늘 뭐 있어?"))
        assertNull(routeAsk("how long is the movie"))
    }

    @Test fun saysBothWays() {
        val way = Way(1500.0, 1200.0, DoubleArray(0))
        assertEquals("시청까지 걸어서 20분 (1.5 km) 정도야. 교통 상황이랑 대중교통은 빼고 계산한 거야.", routeText("시청", way, null, true))
    }
}
