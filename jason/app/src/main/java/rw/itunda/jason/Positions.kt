package rw.itunda.jason

import android.annotation.SuppressLint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock

/** A position no rougher than this is good enough to announce turns by. */
internal const val SHARP = 40f

/**
 * Whether a rough position should be passed on: not while a sharp one is recent, or the arrow would jump
 * to wherever the mobile network guesses between two satellite fixes.
 */
internal fun worthHearing(accuracy: Float, sinceSharpMillis: Long) = accuracy <= SHARP || sinceSharpMillis > 10_000

/**
 * Where the phone is, from every source it has. Satellites alone often give nothing indoors, so the
 * network's and the system's combined positions are listened to as well.
 */
@SuppressLint("MissingPermission")
class Positions(private val manager: LocationManager, private val heard: (Location) -> Unit) {
    private var sharpAt = -60_000L
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = take(location)
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private fun sources(): List<String> {
        val wanted = listOfNotNull(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null,
        )
        return manager.getProviders(true).filter { it in wanted }
    }

    private fun take(location: Location) {
        val now = SystemClock.elapsedRealtime()
        val accuracy = if (location.hasAccuracy()) location.accuracy else 0f
        if (!worthHearing(accuracy, now - sharpAt)) return
        if (accuracy <= SHARP) sharpAt = now
        heard(location)
    }

    /** False when location is switched off altogether. */
    fun start(): Boolean {
        val sources = sources()
        sources.forEach { runCatching { manager.requestLocationUpdates(it, 1_000L, 0f, listener) } }
        // Something the phone found a moment ago gets the way worked out without waiting.
        sources.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .filter { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 120_000_000_000L }
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
            ?.let(::take)
        return sources.isNotEmpty()
    }

    fun stop() = manager.removeUpdates(listener)
}
