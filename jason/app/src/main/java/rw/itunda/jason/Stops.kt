package rw.itunda.jason

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.concurrent.thread
import kotlin.math.max

private const val STATIONS = "stops"
private const val LINE = "ride-line"
private val RIDE_LAYERS = listOf("ride-casing", LINE, "ride-stops", "ride-tags", "ride-walk")
private val FONT = arrayOf("Noto Sans Regular")

/** The mark a line goes by on a station: its number, or the first letter of its name. */
internal fun lineMark(label: String) = Regex("(\\d+)호선$").find(label)?.groupValues?.get(1) ?: label.take(1)

private fun colour(hex: String) = runCatching { Color.parseColor(hex) }.getOrDefault(Color.GRAY)

private fun brush(color: Int, size: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    textSize = size
    textAlign = Paint.Align.CENTER
    typeface = Typeface.DEFAULT_BOLD
}

/** One round badge for each line that calls at a station, side by side. */
private fun badges(density: Float, lines: List<Pair<String, String>>): Bitmap {
    val side = 19 * density
    val step = 16 * density
    val bitmap = Bitmap.createBitmap((side + step * (lines.size - 1)).toInt(), side.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    lines.forEachIndexed { i, (label, hex) ->
        val x = side / 2 + step * i
        canvas.drawCircle(x, side / 2, side / 2, brush(Color.WHITE))
        canvas.drawCircle(x, side / 2, side / 2 - 1.5f * density, brush(colour(hex)))
        val words = brush(Color.WHITE, 11 * density)
        canvas.drawText(lineMark(label), x, side / 2 - (words.ascent() + words.descent()) / 2, words)
    }
    return bitmap
}

/** "승차 모란" on a flag in the line's colour, pointing at the station from above, or from [below]. */
private fun tag(density: Float, words: String, hex: String, below: Boolean): Bitmap {
    val text = brush(Color.WHITE, 12 * density)
    val wide = text.measureText(words) + 18 * density
    val tall = 24 * density
    val point = 6 * density
    val bitmap = Bitmap.createBitmap(wide.toInt(), (tall + point).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val fill = brush(colour(hex))
    val top = if (below) point else 0f
    canvas.drawRoundRect(RectF(0f, top, wide, top + tall), tall / 2, tall / 2, fill)
    canvas.drawCircle(wide / 2, if (below) 4 * density else tall + 2 * density, 3 * density, fill)
    canvas.drawText(words, wide / 2, top + tall / 2 - (text.ascent() + text.descent()) / 2, text)
    return bitmap
}

/** Subway stations as stations: the badges of their lines with the name, and the stops of a ride. */
object Stops {
    /** Swaps the map's plain circles for badged stations, once the line data is to hand. */
    fun stations(context: Context, style: Style, looks: MapLooks, main: (() -> Unit) -> Unit) {
        thread {
            val served = runCatching { Transit.subway(context.applicationContext)?.served() }.getOrNull() ?: return@thread
            main { if (style.isFullyLoaded) add(context, style, looks, served) }
        }
    }

    private fun add(context: Context, style: Style, looks: MapLooks, served: List<Pair<Stop, List<Pair<String, String>>>>) {
        if (style.getSource(STATIONS) != null) return
        val density = context.resources.displayMetrics.density
        val images = HashSet<String>()
        val features = served.map { (stop, lines) ->
            val image = "stop-" + lines.joinToString("|") { it.first + it.second }
            if (images.add(image)) style.addImage(image, badges(density, lines))
            Feature.fromGeometry(Point.fromLngLat(stop.lon, stop.lat)).apply {
                addStringProperty("name", stop.name)
                addStringProperty("icon", image)
                // Where space is short, the station with more lines is the one kept.
                addNumberProperty("rank", -lines.size)
            }
        }
        style.addSource(GeoJsonSource(STATIONS, FeatureCollection.fromFeatures(features)))
        val layer = SymbolLayer(STATIONS, STATIONS).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(11, 0.6f), Expression.stop(14, 1f))),
            PropertyFactory.symbolSortKey(Expression.get("rank")),
            PropertyFactory.textField(Expression.step(Expression.zoom(), Expression.literal(""), Expression.stop(12.5, Expression.get("name")))),
            PropertyFactory.textFont(FONT),
            PropertyFactory.textSize(13f),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textOffset(arrayOf(0f, 0.9f)),
            PropertyFactory.textOptional(true),
            PropertyFactory.textColor(looks.text),
            PropertyFactory.textHaloColor(looks.card),
            PropertyFactory.textHaloWidth(2f),
        )
        layer.minZoom = 11f
        // Never over a ride that is already drawn, and hidden while one is.
        if (style.getLayer(RIDE_LAYERS[0]) != null) {
            layer.setProperties(PropertyFactory.visibility(Property.NONE))
            style.addLayerBelow(layer, RIDE_LAYERS[0])
        } else {
            style.addLayer(layer)
        }
        listOf("station-dot", "station-name").forEach { style.getLayer(it)?.setProperties(PropertyFactory.visibility(Property.NONE)) }
    }

    /** Draws a journey with a dot at every stop and a flag where to get on, change and get off. None clears it. */
    fun ride(context: Context, style: Style, looks: MapLooks, rides: List<Ride>) {
        RIDE_LAYERS.forEach { style.removeLayer(it) }
        listOf("ride-path", "ride-points", "ride-flags", "ride-walks").forEach { style.removeSource(it) }
        style.getLayer(STATIONS)?.setProperties(PropertyFactory.visibility(if (rides.isEmpty()) Property.VISIBLE else Property.NONE))
        if (rides.isEmpty()) return
        val density = context.resources.displayMetrics.density
        fun at(stop: Stop) = Point.fromLngLat(stop.lon, stop.lat)
        fun feature(stop: Stop, hex: String) = Feature.fromGeometry(at(stop)).apply {
            addStringProperty("colour", hex)
            addStringProperty("name", stop.name)
        }
        val paths = rides.map { ride ->
            val road = ride.path?.let { p -> (0 until p.size / 2).map { Point.fromLngLat(p[it * 2 + 1], p[it * 2]) } }
            Feature.fromGeometry(LineString.fromLngLats(road ?: ride.stops.map(::at))).apply { addStringProperty("colour", ride.colour) }
        }
        val walks = rides.flatMap { it.walks }.map { p ->
            Feature.fromGeometry(LineString.fromLngLats((0 until p.size / 2).map { Point.fromLngLat(p[it * 2 + 1], p[it * 2]) }))
        }
        val points = rides.flatMap { ride -> ride.stops.map { feature(it, ride.colour) } }
        val flags = rides.mapIndexed { i, ride -> Triple(ride.stops.first(), (if (i == 0) "승차 " else "환승 ") + ride.stops.first().name, ride.colour) } +
            Triple(rides.last().stops.last(), "하차 " + rides.last().stops.last().name, rides.last().colour)
        val flagged = flags.mapIndexed { i, (stop, words, hex) ->
            // Changes are often a few stops apart, so the flags take turns above and below.
            val below = i % 2 == 1
            val image = "tag-$words$hex$below"
            style.addImage(image, tag(density, words, hex, below))
            // Getting on and off matter most where flags would collide.
            feature(stop, hex).apply {
                addStringProperty("icon", image)
                addStringProperty("anchor", if (below) "top" else "bottom")
                addNumberProperty("rank", if (i == 0 || i == flags.lastIndex) 0 else max(1, i))
            }
        }
        style.addSource(GeoJsonSource("ride-path", FeatureCollection.fromFeatures(paths)))
        style.addSource(GeoJsonSource("ride-walks", FeatureCollection.fromFeatures(walks)))
        style.addSource(GeoJsonSource("ride-points", FeatureCollection.fromFeatures(points)))
        style.addSource(GeoJsonSource("ride-flags", FeatureCollection.fromFeatures(flagged)))
        val round = arrayOf(PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
        style.addLayer(LineLayer(RIDE_LAYERS[0], "ride-path").withProperties(*round, PropertyFactory.lineColor(looks.card), PropertyFactory.lineWidth(11f)))
        style.addLayer(LineLayer(LINE, "ride-path").withProperties(*round, PropertyFactory.lineColor(Expression.get("colour")), PropertyFactory.lineWidth(7f)))
        // On foot: a dotted line, as map apps draw it.
        style.addLayer(
            LineLayer(RIDE_LAYERS[4], "ride-walks").withProperties(
                *round, PropertyFactory.lineColor(looks.faint), PropertyFactory.lineWidth(5f),
                PropertyFactory.lineDasharray(arrayOf(0.1f, 1.8f)),
            ),
        )
        style.addLayer(
            CircleLayer("ride-stops", "ride-points").withProperties(
                PropertyFactory.circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(9, 2.5f), Expression.stop(14, 6f))),
                PropertyFactory.circleColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(2f),
                PropertyFactory.circleStrokeColor(Expression.get("colour")),
            ),
        )
        style.addLayer(
            SymbolLayer("ride-tags", "ride-flags").withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconAnchor(Expression.get("anchor")),
                PropertyFactory.symbolSortKey(Expression.get("rank")),
                PropertyFactory.iconAllowOverlap(true),
            ),
        )
    }
}
