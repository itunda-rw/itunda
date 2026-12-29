package rw.itunda.jason

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteTest {
    private class Edge(val a: Int, val b: Int, val meters: Float, val kmh: Int, val flags: Int)

    private fun router(nodes: List<Pair<Int, Int>>, edges: List<Edge>, bans: List<Pair<Int, Int>> = emptyList()): Router {
        val bytes = ByteArrayOutputStream()
        val name = "테헤란로".toByteArray()
        DataOutputStream(bytes).run {
            writeBytes("JRD3")
            listOf(nodes.size, edges.size, 1, bans.size, 0).forEach(::writeInt)
            nodes.forEach { writeInt(it.first); writeInt(it.second) }
            nodes.forEach { writeByte(3) }
            edges.forEach { writeInt(it.a); writeInt(it.b); writeFloat(it.meters); writeInt(0); writeInt(0); writeByte(it.kmh); writeByte(it.flags) }
            val around = nodes.indices.map { n -> edges.indices.filter { edges[it].a == n || edges[it].b == n } }
            around.runningFold(0) { sum, at -> sum + at.size }.forEach(::writeInt)
            around.flatten().forEach(::writeInt)
            bans.forEach { writeInt(it.first); writeInt(it.second) }
            writeInt(0)
            writeInt(name.size)
            write(name)
        }
        return Router(ByteBuffer.wrap(bytes.toByteArray()))
    }

    // Three junctions in a row, about 88 m apart. The first stretch is one way for cars, with a long way back round.
    private val town = router(
        listOf(37_500000 to 127_000000, 37_500000 to 127_001000, 37_500000 to 127_002000, 37_501000 to 127_000500),
        listOf(Edge(0, 1, 90f, 20, 3), Edge(1, 2, 90f, 20, 7), Edge(1, 3, 130f, 20, 7), Edge(3, 0, 130f, 20, 3)),
    )

    private fun go(from: Double, to: Double, how: By) = town.route(37.5, from, 37.5, to, how)

    @Test fun walkingGoesStraight() {
        val way = go(127.002, 127.0, By.Walk)!!
        assertEquals(180.0, way.meters, 0.1)
        assertEquals(144.0, way.seconds, 0.1)
        assertEquals(127.002, way.line[1], 1e-6)
        assertEquals(127.0, way.line.last(), 1e-6)
    }

    @Test fun carsKeepToOneWayStreets() {
        assertEquals(180.0, go(127.0, 127.002, By.Drive)!!.meters, 0.1)
        assertEquals(350.0, go(127.002, 127.0, By.Drive)!!.meters, 0.1)
    }

    // A crossroads in the middle: west 0, centre 1, east 2, north 3, and a way from north back to the west.
    private val corners = listOf(37_500000 to 127_000000, 37_500000 to 127_001000, 37_500000 to 127_002000, 37_501000 to 127_001000)
    private val streets = listOf(Edge(0, 1, 90f, 20, 7), Edge(1, 2, 90f, 20, 7), Edge(1, 3, 110f, 20, 7), Edge(2, 3, 150f, 20, 7))

    @Test fun saysWhereToTurn() {
        val way = router(corners, streets).route(37.5, 127.0, 37.501, 127.001, By.Walk)!!
        assertEquals(listOf(Turn(Turning.Left, 90.0, "테헤란로")), way.turns)
    }

    @Test fun carsDoNotMakeABannedTurn() {
        val town = router(corners, streets, bans = listOf(0 to 2))
        assertEquals(330.0, town.route(37.5, 127.0, 37.501, 127.001, By.Drive)!!.meters, 0.1)
        assertEquals(200.0, town.route(37.5, 127.0, 37.501, 127.001, By.Walk)!!.meters, 0.1)
    }

    @Test fun guidesAlongTheWay() {
        val guide = Guide(router(corners, streets).route(37.5, 127.0, 37.501, 127.001, By.Walk)!!, By.Walk, true)
        assertEquals("90미터 앞에서 좌회전, 테헤란로.", guide.update(37.5, 127.0).say)
        assertNull(guide.update(37.5, 127.0001).say)
        assertEquals("좌회전, 테헤란로", guide.update(37.5, 127.00085).say)
        assertNull(guide.update(37.5, 127.00095).say)
        assertEquals(true, guide.update(37.50095, 127.001).arrived)
    }

    @Test fun noticesWhenTheyLeaveTheWay() {
        val guide = Guide(router(corners, streets).route(37.5, 127.0, 37.501, 127.001, By.Walk)!!, By.Walk, false)
        repeat(2) { assertEquals(false, guide.update(37.498, 127.0).lost) }
        assertEquals(true, guide.update(37.498, 127.0).lost)
    }

    @Test fun findsKindsOfPlaceNearby() {
        assertEquals("카페", nearbyAsk("근처 카페 알려줘")?.label)
        assertEquals("약국", nearbyAsk("pharmacies near me")?.label)
        assertEquals("지하철역", nearbyAsk("가까운 지하철역 어디야?")?.label)
        assertNull(nearbyAsk("어제 카페 갔었어"))
        val spots = listOf(
            Spot("멀다", "", "cafe", 37.6, 127.0), Spot("가깝다", "", "cafe", 37.501, 127.0),
            Spot("약", "", "pharmacy", 37.5, 127.0), Spot("중간", "", "cafe", 37.505, 127.0),
        )
        assertEquals(listOf("가깝다", "중간"), PlaceSearch.closest(spots, setOf("cafe"), 37.5, 127.0).map { it.name })
    }

    @Test fun offTheMapIsNoRoute() {
        assertNull(go(127.0, 127.1, By.Walk))
    }

    @Test fun understandsHowLongAndTheWay() {
        assertEquals(RouteAsk("강남역"), routeAsk("강남역까지 얼마나 걸려?"))
        assertEquals(RouteAsk("강남역", "서울역", mode = By.Walk), routeAsk("서울역에서 강남역까지 걸어서 몇 분 걸려"))
        assertEquals(RouteAsk("시청", show = true), routeAsk("시청 가는 길 알려줘"))
        assertEquals(RouteAsk("홍대입구역", train = true), routeAsk("홍대입구역까지 지하철로 얼마나 걸려"))
        assertEquals(RouteAsk("잠실", show = true, train = true), routeAsk("잠실 지하철로 가는 길 알려줘"))
        assertEquals(RouteAsk("Jamsil", train = true), routeAsk("How long to Jamsil by subway?"))
        assertEquals(RouteAsk("City Hall", "Seoul Station", show = true), routeAsk("Directions to City Hall from Seoul Station"))
        assertEquals(RouteAsk("Gangnam Station", mode = By.Walk), routeAsk("How long does it take to walk to Gangnam Station?"))
        assertNull(routeAsk("치과까지 40분 걸려"))
        assertNull(routeAsk("오늘 뭐 있어?"))
        assertNull(routeAsk("how long is the movie"))
    }

    @Test fun saysBothWays() {
        val way = Way(1500.0, 1200.0, DoubleArray(0))
        assertEquals("시청까지 걸어서 20분 (1.5 km) 정도야. 교통 상황, 열차 시간표, 버스는 빼고 계산한 거야.", routeText("시청", way, null, true))
    }
}
