package rw.itunda.maps

import java.nio.ByteBuffer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapsTest {
    private val router = Router(ByteBuffer.wrap(javaClass.getResourceAsStream("/grid.bin")!!.readBytes()))

    @Test fun findsAWayAcrossTheBlocksByMotoCarAndFoot() {
        val moto = router.route(-1.95, 30.06, -1.948, 30.062, By.Moto)!!
        val car = router.route(-1.95, 30.06, -1.948, 30.062, By.Drive)!!
        val walk = router.route(-1.95, 30.06, -1.948, 30.062, By.Walk)!!
        assertEquals(445.0, moto.meters, 10.0)
        assertTrue(moto.seconds < car.seconds && car.seconds < walk.seconds)
        // One block up and one across: a turn at a junction of three roads.
        assertNotNull(router.route(-1.95, 30.06, -1.949, 30.061, By.Moto)!!.turns.firstOrNull())
    }

    @Test fun saysACrossingDrawnAsSeveralCornersOnce() {
        fun turn(kind: Turning, at: Double, was: String, onto: String, before: Double, after: Double) =
            Turn(kind, at, onto, was = was, before = before, after = after)
        // Left, then right again straight away, still on the same road: nothing to say.
        val jog = listOf(turn(Turning.Left, 100.0, "A", "A", 0.0, -60.0), turn(Turning.Right, 150.0, "A", "A", -60.0, 0.0))
        assertTrue(tidy(jog, 90.0).isEmpty())
        // Two short corners that add up to one left turn onto another road.
        val crossing = listOf(turn(Turning.Left, 100.0, "A", "", 0.0, -45.0), turn(Turning.Left, 140.0, "", "B", -45.0, -90.0))
        val one = tidy(crossing, 90.0).single()
        assertEquals(Turning.Left, one.kind)
        assertEquals("turn left onto B", turnWords(one, false))
        // Far enough apart, both are said.
        assertEquals(2, tidy(listOf(crossing[0], crossing[1].copy(at = 600.0)), 90.0).size)
    }

    @Test fun saysWhichWayOutOfARoundabout() {
        val ring = Router(ByteBuffer.wrap(javaClass.getResourceAsStream("/ring.bin")!!.readBytes()))
        fun said(toLat: Double, toLon: Double) = ring.route(-1.9515, 30.06, toLat, toLon, By.Drive)!!.turns.map { turnWords(it, false) }
        assertEquals(listOf("at the roundabout, take the 1st exit onto East Road"), said(-1.95, 30.0615))
        assertEquals(listOf("at the roundabout, take the 2nd exit onto North Road"), said(-1.9485, 30.06))
        assertEquals(listOf("at the roundabout, take the 3rd exit onto West Road"), said(-1.95, 30.0585))
    }

    @Test fun findsTheCamerasBesideAWayInTheOrderTheyArePassed() {
        val line = doubleArrayOf(-1.95, 30.06, -1.95, 30.07)
        val found = Cameras.along(listOf(Camera(-1.9501, 30.068, 40), Camera(-1.96, 30.065, 60), Camera(-1.95, 30.062, 0)), line)
        assertEquals(listOf(0, 40), found.map { it.camera.limit })
        assertEquals(222.0, found.first().at, 5.0)
    }

    @Test fun readsTheSpotInWhatPeopleSend() {
        val code = PlusCode.of(-1.95, 30.059)
        listOf(
            "geo:-1.95,30.059", "geo:0,0?q=-1.95,30.059(Home)", "https://maps.google.com/?q=-1.95%2C30.059",
            "https://www.openstreetmap.org/?mlat=-1.95&mlon=30.059#map=18/-1.95/30.059", "We are here: $code, come in", "-1.95, 30.059",
        ).forEach { text ->
            val (lat, lon) = spotIn(text) ?: throw AssertionError("not read: $text")
            assertEquals(text, -1.95, lat, 0.0001)
            assertEquals(text, 30.059, lon, 0.0001)
        }
        assertNull(spotIn("https://maps.app.goo.gl/AbCd123"))
        assertNull(spotIn("geo:37.4,127.1"))
        assertNull(spotIn("Call me on 0788.123"))
    }

    @Test fun walkingFromTheRoadToAHouseIsNotLeavingTheRoute() {
        // The road runs east for 200 m; the house is 110 m north of its end, and the path to it bends.
        val line = doubleArrayOf(-1.95, 30.060, -1.95, 30.0618, -1.949, 30.0618)
        val guide = Guide(Way(311.0, 120.0, line, onFoot = 111.0), By.Moto, false)
        repeat(4) {
            val step = guide.update(-1.9495, 30.0610)
            assertTrue(step.banner, !step.lost && !step.arrived && "on foot, north-east" in step.banner.lowercase())
        }
        assertTrue(guide.update(-1.94902, 30.0618).arrived)
    }

    @Test fun settingOffFromOffTheRoadIsNotLeavingItUntilTheyGoFarther() {
        val guide = Guide(Way(1000.0, 200.0, doubleArrayOf(-1.95, 30.06, -1.95, 30.069)), By.Moto, false)
        // 110 m north of the start, four times over.
        repeat(4) { assertTrue(guide.update(-1.949, 30.06).let { !it.lost && "walk to the road, south" in it.banner.lowercase() }) }
        // And then off the other way altogether.
        assertTrue((1..4).map { guide.update(-1.946, 30.06) }.last().lost)
    }

    @Test fun drawsTheWalkAsDashesFromEndToEnd() {
        val dashes = OffRoad.dashes(-1.95, 30.06, -1.949, 30.06)
        assertEquals(-1.95, dashes.first()[0], 1e-9)
        assertEquals(-1.949, dashes.last()[2], 1e-9)
        assertTrue(dashes.size > 5)
    }

    @Test fun theScaleIsARoundNumberThatFits() {
        assertEquals(listOf(50, 100, 200, 500, 1000, 20000), listOf(99.0, 100.0, 499.0, 500.0, 1999.0, 26_000.0).map(::scaleStep))
    }

    @Test fun understandsWhatASpotIsCalledInTheStreet() {
        assertEquals("KN 3 Road", Nicknames.official("  Peyaje "))
        assertEquals("lando", Nicknames.bare("Kwa  Lando"))
        assertNull(Nicknames.bare("Kwame hotel"))
        assertNull(Nicknames.official("Kimironko"))
    }

    @Test fun theSameJourneyAgainMovesToTheTopAndOnlyFourAreKept() {
        fun to(i: Int, mode: String = "Moto") = RecentRoutes.Route(null, Spot("$i", "", "pin", -1.95, 30.0 + i * 0.01), mode)
        var list = emptyList<RecentRoutes.Route>()
        (1..5).forEach { list = RecentRoutes.newestFirst(list, to(it)) }
        assertEquals(listOf("5", "4", "3", "2"), list.map { it.to.name })
        list = RecentRoutes.newestFirst(list, to(3, "Walk"))
        assertEquals(listOf("3", "5", "4", "2"), list.map { it.to.name })
        assertEquals("Walk", list.first().mode)
    }

    @Test fun givesNoWayFromFarOffTheMap() = assertNull(router.route(-2.5, 29.0, -1.948, 30.062, By.Moto))

    @Test fun searchPutsTownsAndExactNamesFirst() {
        val list = listOf(
            Spot("Kimironko Pharmacy", "", "pharmacy", -1.9, 30.1),
            Spot("Kimironko Market", "Isoko rya Kimironko", "marketplace", -1.95, 30.126),
            Spot("Kimironko", "", "suburb", -1.95, 30.12),
        )
        assertEquals("Kimironko", PlaceSearch.search(list, "kimironko").first().name)
        assertEquals("Kimironko Market", PlaceSearch.search(list, "isoko").first().name)
    }

    @Test fun saysTurnsInBothLanguages() {
        val turn = Turn(Turning.Left, 10.0, "KN 3 Rd")
        assertEquals("turn left onto KN 3 Rd", turnWords(turn, false))
        assertEquals("kata ibumoso, KN 3 Rd", turnWords(turn, true))
        assertEquals("1 h 5 min", duration(3900.0))
        assertEquals("1.5 km", distance(1500.0))
        assertTrue(onTheMap(-1.94, 30.06))
    }

    @Test fun findsABusStraightThroughOrWithOneChange() {
        fun stop(i: Int, j: Int) = BusStop("S$i$j", -1.95 + i * 0.01, 30.06 + j * 0.01)
        val stops = listOf(stop(0, 0), stop(0, 2), stop(0, 4), stop(2, 4), stop(4, 4))
        val bus = Bus(stops, listOf(BusLine("101", listOf(0, 1, 2)), BusLine("202", listOf(2, 3, 4))))
        assertEquals(listOf("101"), bus.trips(-1.95, 30.06, -1.95, 30.08).first().legs.map { it.number })
        assertEquals(listOf("101", "202"), bus.trips(-1.95, 30.06, -1.91, 30.10).first().legs.map { it.number })
        assertTrue(bus.trips(-1.91, 30.10, -1.95, 30.06).isEmpty())
        assertEquals("202", bus.calling(-1.95, 30.10).single().number)
    }

    @Test fun takesThePavedWayRoundWhenAsked() {
        val way = router.route(-1.95, 30.06, -1.948, 30.062, By.Drive, Prefer.Shortest)!!
        assertEquals(445.0, way.meters, 10.0)
        assertEquals(0.0, way.unpaved, 0.0)
    }

    @Test
    fun `fares match the examples RURA prints`() {
        assertEquals(237, Fares.kigaliBus(1_500.0))
        assertEquals(326, Fares.kigaliBus(5_000.0))
        assertEquals(504, Fares.kigaliBus(10_000.0))
        assertEquals(400, Fares.moto(800.0))
        assertEquals(751, Fares.moto(5_000.0))
    }

    @Test
    fun `a corner is named after what stands on it`() {
        val around = listOf(
            Spot("Corner Hotel", "", "hotel", -1.95000, 30.06000),
            Spot("SP Fuel", "", "fuel", -1.95020, 30.06000),
            Spot("Far Market", "", "marketplace", -1.95100, 30.06000),
        )
        assertEquals("SP Fuel", landmark(around, -1.95, 30.06))
        assertEquals("", landmark(around, -1.96, 30.06))
        val turn = Turn(Turning.Right, 100.0, "KN 4 Ave", by = "SP Fuel")
        assertEquals("turn right by SP Fuel onto KN 4 Ave", turnWords(turn, false))
    }

    @Test
    fun `opening hours say whether a place is open`() {
        val week = "Mo-Fr 08:00-17:00; Sa 09:00-13:00; Su off; PH off"
        assertEquals(true, openNow(week, 0, 9 * 60))
        assertEquals(false, openNow(week, 0, 18 * 60))
        assertEquals(true, openNow(week, 5, 12 * 60))
        assertEquals(false, openNow(week, 6, 12 * 60))
        assertEquals(true, openNow("18:00-02:00", 2, 60))
        assertEquals(true, openNow("24/7", 6, 0))
        assertEquals(null, openNow("sunrise-sunset", 0, 600))
        assertEquals(null, openNow("", 0, 600))
    }

    @Test
    fun `a photo is shown only for the place it names`() {
        val photo = Photo("Kigali Genocide Memorial", -1.9302, 30.0605, "A", "CC BY 4.0", "page")
        assertEquals(true, shows(photo, "Kigali Genocide Memorial", -1.9308, 30.0607))
        assertEquals(false, shows(photo, "Memorial Cafe", -1.9302, 30.0605))
        assertEquals(false, shows(photo, "Kigali Genocide Memorial", -2.6000, 29.7400))
    }

    @Test
    fun `two halves of a journey count on from one another`() {
        val first = Way(100.0, 10.0, doubleArrayOf(1.0, 2.0), listOf(Turn(Turning.Left, 40.0, "A")), 5.0)
        val second = Way(200.0, 20.0, doubleArrayOf(3.0, 4.0), listOf(Turn(Turning.Right, 50.0, "B")), 0.0)
        val both = first.then(second)
        assertEquals(300.0, both.meters, 0.0)
        assertEquals(listOf(40.0, 150.0), both.turns.map { it.at })
        assertEquals(4, both.line.size)
        assertEquals(5.0, both.unpaved, 0.0)
    }

    @Test
    fun `a point is inside an area but not inside its hole`() {
        val bytes = java.nio.ByteBuffer.allocate(4 + 2 * (4 + 5 * 8))
        bytes.putInt(2)
        for ((low, high) in listOf(0 to 10_000_000, 4_000_000 to 6_000_000)) {
            bytes.putInt(5)
            listOf(low to low, low to high, high to high, high to low, low to low).forEach { bytes.putInt(it.first).putInt(it.second) }
        }
        val outline = Areas.rings(bytes.array())
        assertEquals(2, outline.size)
        assertTrue(Areas.inside(1.0, 1.0, outline))
        assertFalse(Areas.inside(5.0, 5.0, outline))
        assertFalse(Areas.inside(11.0, 5.0, outline))
    }

    @Test
    fun `a journey between towns is charged by the kilometre`() {
        assertEquals(3867, Fares.intercityBus(93_000.0))
    }

    private val fares = OfficialFares.parse(java.io.File("src/main/assets/intercity-fares.tsv").readLines().asSequence())
    private val nyabugogo = -1.9396 to 30.0445
    private val huye = -2.6053 to 29.7401

    @Test
    fun `the whole of RURA's table is carried, with its printed fares`() {
        assertEquals(605, fares.size)
        assertEquals(11445, fares.first { it.from == "Nyabugogo" && it.to == "Kamembe" && it.via == "Huye" }.fare)
        // The table works in steps of 19.8 francs; a figure misread from the scan would fall between them.
        fares.forEach { assertTrue("${it.from}-${it.to} ${it.fare}", Math.abs(it.fare - 19.8 * Math.round(it.fare / 19.8)) < 3.5) }
    }

    @Test
    fun `a journey between two towns of the table has its official fare, both ways`() {
        assertEquals(5068, OfficialFares.find(fares, -1.9441 to 30.0619, huye, 5_200)?.fare)
        val back = OfficialFares.find(fares, huye, nyabugogo, 5_200)
        assertEquals("Huye" to 5068, back?.from to back?.fare)
        // Two roads to Kamembe: the road distance says which.
        assertEquals("Karongi", OfficialFares.find(fares, nyabugogo, -2.484 to 28.908, 10_100)?.via)
    }

    @Test
    fun `away from the table's towns no official fare is claimed`() {
        assertNull(OfficialFares.find(fares, nyabugogo, -2.45 to 29.45, 6_000))
        assertNull(OfficialFares.find(fares, nyabugogo, huye, 1_000))
    }

    @Test
    fun `fares are found by town, from the town typed, and Kigali means Nyabugogo`() {
        val musanze = FareScreen.matching(fares, "musanze")
        assertTrue(musanze.size > 5 && musanze.all { it.from.startsWith("Musanze") || it.to.startsWith("Musanze") || it.via.contains("Musanze") })
        assertEquals(3821, FareScreen.matching(fares, "Kigali Musanze").first { it.from == "Nyabugogo" && it.to == "Musanze" }.fare)
        assertEquals("Huye", FareScreen.matching(fares, "huye nyabugogo").first { it.fare == 5068 }.from)
        assertTrue(FareScreen.matching(fares, "").all { it.from == "Nyabugogo" || it.to == "Nyabugogo" })
        assertTrue(FareScreen.matching(fares, "Seongnam").isEmpty())
    }

    @Test
    fun `a shared place says its number and its name once`() {
        val link = spotLink(-1.95, 30.059)
        val area = "Rugarama village, Kimihurura sector"
        assertEquals(
            "13 KN 27 Street\n$area\n$link",
            sharedPlace("13 KN 27 Street", "13 KN 27 Street", "KN 27 Street", area, "", link),
        )
        assertEquals(
            "Dropped pin\n12 KN 78 Street (estimated number)\n$area\n$link",
            sharedPlace("Dropped pin", "12 KN 78 Street · itunda estimate", "KN 78 Street", area, "", link),
        )
        assertEquals("Shop\nKN 78 Street, $area\n$link", sharedPlace("Shop", null, "KN 78 Street", area, "", link))
    }

    @Test
    fun `the words for finding a door travel with the place`() {
        val link = spotLink(-1.95, 30.059)
        val sent = sharedPlace("Home", null, "KN 78 Street", "", "", link, "Blue gate, after the kiosk")
        assertEquals("Blue gate, after the kiosk", findWords(sent))
        assertEquals(-1.95 to 30.059, spotIn(sent))
        // A one-line search box runs the link on after the words.
        assertEquals("Blue gate, after the kiosk", findWords(sent.replace('\n', ' ')))
        assertEquals("urugi rw'icyatsi", findWords("Uko wahagera: urugi rw'icyatsi\n$link"))
        assertEquals("", findWords("Come over: $link"))
    }

    @Test
    fun `google is only linked to, and street view only where it was driven`() {
        assertTrue(streetViewLikely(-1.95, 30.059))
        assertFalse(streetViewLikely(-2.6, 29.74))
        assertEquals("https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=-1.95,30.059", streetViewUrl(-1.95, 30.059))
        assertTrue(trafficUrl(-1.95 to 30.059, -1.94 to 30.1).contains("origin=-1.95,30.059&destination=-1.94,30.1"))
    }

    @Test
    fun `umuganda and car free mornings are warned of`() {
        fun at(date: Int, hour: Int) = rwandaNow().apply { clear(); set(2027, java.util.Calendar.JANUARY, date, hour, 0) }
        assertEquals(RoadDay.Umuganda, roadDay(at(30, 9)))
        assertNull(roadDay(at(23, 9)))
        assertEquals(RoadDay.CarFree, roadDay(at(3, 9)))
        assertEquals(RoadDay.CarFree, roadDay(at(17, 9)))
        assertNull(roadDay(at(10, 9)))
        assertTrue(roadNotice(at(2, 16), true)!!.contains("tomorrow"))
        assertNull(roadNotice(at(2, 16), false))
        assertTrue(roadNotice(at(30, 7), false)!!.contains("today"))
        // Over by late morning.
        assertNull(roadNotice(at(30, 12), false))
    }

    @Test
    fun `someone waiting is sent the time and a spot the map can read back`() {
        val words = onTheWay("Home", "14:20", -1.9441, 30.0619)
        assertTrue(words.contains("14:20"))
        assertEquals(-1.9441 to 30.0619, spotIn(words))
    }

    @Test
    fun `a house code leads back to the house`() {
        assertTrue(PlusCode.of(47.365590, 8.524997).startsWith("8FVC9G8F+6X"))
        val (lat, lon) = PlusCode.read(PlusCode.of(-1.95, 30.059))!!
        assertTrue(PlaceSearch.meters(lat, lon, -1.95, 30.059) < 4.0)
        assertEquals(null, PlusCode.read("kigali"))
        assertEquals(-1.95 to 30.059, coordinates("-1.95, 30.059"))
        assertEquals(null, coordinates("12.5, 30.0"))
    }

    @Test
    fun `a plot number is read however it is padded`() {
        assertEquals("1/02/09/02/9430", Parcels.upi("1/2/9/2/9430"))
        assertEquals("Gasabo", Parcels.district("1/02/09/02/9430"))
        assertEquals("Kigali_Parcels", Parcels.service("Gasabo"))
        assertEquals("Rubavu_Parcels", Parcels.service(Parcels.district("3/03/01/01/5")!!))
        assertEquals(null, Parcels.upi("KG 11 Ave"))
    }

    @Test
    fun `offices are found by their level, and Kinyarwanda plurals name a kind`() {
        val places = listOf(
            Spot("Kimironko", "", "suburb", -1.9426, 30.1382),
            Spot("Rwanda Agriculture Board", "", "government", -1.9427, 30.1383),
            Spot("Kimironko Sector Office", "", "government", -1.9500, 30.1300),
            Spot("Gasabo District Office", "", "townhall", -1.9100, 30.1200),
            Spot("GS Kimironko", "", "school", -1.9430, 30.1390),
        )
        fun first(query: String) = understand(places, emptyList(), query, null).spots.firstOrNull()?.name
        assertEquals("Kimironko Sector Office", first("ibiro by'umurenge wa Kimironko"))
        assertEquals("Gasabo District Office", first("district office Kimironko"))
        assertEquals("GS Kimironko", first("amashuri i Kimironko"))
    }

    @Test
    fun `search understands kinds, areas, short streets and slips of spelling`() {
        val places = listOf(
            Spot("Kimironko", "", "suburb", -1.9426, 30.1382),
            Spot("Vine Pharmacy", "", "pharmacy", -1.9430, 30.1390),
            Spot("Town Pharmacy", "", "pharmacy", -1.9500, 30.0600),
            Spot("BPR Bank Kimironko Road", "", "bank", -1.9440, 30.1370),
            Spot("BPR", "", "bank", -1.9501, 30.0601),
            Spot("KN 5 Road", "", "street", -1.9500, 30.0620),
            Spot("KN 50 Street", "", "street", -1.9502, 30.0602),
            Spot("Nyabugogo", "", "bus_stop", -1.9390, 30.0440),
        )
        fun first(query: String) = understand(places, emptyList(), query, null).spots.firstOrNull()?.name
        assertEquals("Vine Pharmacy", first("pharmacy Kimironko"))
        assertEquals("Vine Pharmacy", first("farumasi hafi ya Kimironko"))
        // From Korea, "pharmacy" means the ones in Kigali.
        assertEquals("Town Pharmacy", understand(places, emptyList(), "pharmacy", 37.4 to 127.1).spots.first().name)
        assertEquals("KN 5 Road", first("kn 5 rd"))
        assertEquals("KN 5 Road", first("KN5 Ave"))
        assertEquals("BPR Bank Kimironko Road", first("BPR kimironko"))
        assertEquals("Nyabugogo", first("nyabugoro"))
        assertEquals("Kimironko", first("kimilonko"))
        assertNull(first("zzzzzz"))
        assertEquals(1, edits("remera", "rmeera", 2))
    }

    @Test
    fun `an address names the best known thing close by`() {
        val around = listOf(
            Spot("Small Hotel", "", "hotel", -1.95005, 30.0600),
            Spot("SP Station", "", "fuel", -1.9508, 30.0600),
            Spot("Far Market", "", "marketplace", -1.9530, 30.0600),
        )
        assertEquals("SP Station", nearby(around, -1.9500, 30.0600)?.first)
        assertNull(nearby(around.drop(2), -1.9500, 30.0600))
    }

    @Test
    fun `names are written only where they have room`() {
        fun at(lat: Double) = Spot("x", "", "cafe", lat, 30.06)
        assertEquals(setOf(0, 2), toName(listOf(at(-1.9500), at(-1.9501), at(-1.9600))))
        assertEquals(setOf(0), toName(listOf(at(-1.95))))
    }

    @Test
    fun `an area's name means the area before a hotel that borrows it`() {
        val suburb = Spot("Kimironko", "", "suburb", -1.94, 30.13)
        val hotel = Spot("Kimironko", "", "hotel", -1.95, 30.12)
        val market = Spot("Kimironko Market", "", "marketplace", -1.95, 30.126)
        val sector = Spot("Kimironko", "", "sector", -1.93, 30.12)
        assertEquals(listOf(suburb, sector, market, hotel), PlaceSearch.areasFirst(listOf(suburb, hotel, market), listOf(sector), "kimironko"))
        assertEquals(listOf(hotel), PlaceSearch.areasFirst(listOf(hotel), emptyList(), "kimironko"))
    }

    @Test
    fun `trying again keeps what has arrived or is arriving`() {
        assertEquals(MapStore.Next.Take, MapStore.next(8))
        listOf(1, 2, 4).forEach { assertEquals(MapStore.Next.Leave, MapStore.next(it)) }
        listOf(16, null).forEach { assertEquals(MapStore.Next.Start, MapStore.next(it)) }
    }

    @Test
    fun `a box is framed at the zoom that just holds it`() {
        val (lat, lon, zoom) = fitted(-1.96, 30.05, -1.94, 30.09, 800.0, 800.0, 2.0)
        assertEquals(-1.95, lat, 1e-4)
        assertEquals(30.07, lon, 1e-9)
        // Its width, the longer side, fills the 800 pixels and no more.
        assertEquals(800.0, 0.04 / 360 * 1024 * Math.pow(2.0, zoom), 0.5)
        assertEquals(17.0, fitted(-1.95, 30.06, -1.95, 30.06, 800.0, 800.0, 2.0).third, 0.0)
    }
}
