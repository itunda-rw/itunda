package rw.itunda.maps

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Official fares, set by RURA. They change: check these against rura.rw/publications when they do.
 */
object Fares {
    /** Moto with a meter, the tariff of August 2022: 400 francs covers 2 km, then by the kilometre. */
    fun moto(meters: Double): Int {
        val km = meters / 1000
        return (400 + 117 * (km.coerceIn(2.0, 40.0) - 2) + 205 * (km - 40).coerceAtLeast(0.0)).roundToInt()
    }

    /** One bus ride in Kigali, approved 5 April 2026: a rate per kilometre, dearer for short rides. */
    fun kigaliBus(meters: Double): Int {
        val km = ceil(meters / 1000).toInt().coerceAtLeast(1)
        val times = when {
            km == 1 -> 4.0
            km == 2 -> 2.0
            km == 3 -> 1.5
            km == 4 -> 1.2
            km == 5 -> 1.1
            km <= 7 -> 1.0
            km <= 9 -> 0.9
            km <= 15 -> 0.85
            km <= 20 -> 0.8
            else -> 0.75
        }
        return (59.28 * times * km).roundToInt()
    }

    /** A seat on a bus between towns, at the rate approved on 5 April 2026. The published fare for a line may differ a little. */
    fun intercityBus(meters: Double): Int = (41.58 * meters / 1000).roundToInt()

    /** Both ends inside the box around Kigali, where the city bus fare applies. */
    fun inKigali(lat: Double, lon: Double) = lat in -2.08..-1.84 && lon in 29.98..30.28
}
