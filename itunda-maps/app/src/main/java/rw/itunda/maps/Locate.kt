package rw.itunda.maps

import android.app.Activity
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/** How long to wait for a sharp fix before making do with the best there is. */
private const val PATIENCE = 20_000L

/**
 * Where the phone is now, asked for afresh: a remembered position may be from this morning, and whoever it is sent
 * to would go there. [found] hears the first fix and then any sharper one, until a sharp one or time is up.
 */
internal class Locate(private val activity: Activity, private val map: () -> MapLibreMap?, private val mine: SendMine) {
    private val later = Handler(Looper.getMainLooper())
    private var best: Float = Float.MAX_VALUE
    private val positions = Positions(activity.getSystemService(LocationManager::class.java), ::heard)
    private val giveUp = Runnable {
        stop()
        if (best == Float.MAX_VALUE) say(t("Can't find you yet. Try again in the open.", "Ntituragubona. Ongera ugerageze uri hanze."))
    }

    private fun say(words: String) = Toast.makeText(activity, words, Toast.LENGTH_LONG).show()

    private fun heard(at: Location) {
        val accuracy = if (at.hasAccuracy()) at.accuracy else SHARP
        if (accuracy >= best) return
        best = accuracy
        show(at.latitude, at.longitude, if (at.hasAccuracy()) at.accuracy else null)
        if (accuracy <= SHARP) stop()
    }

    /** The map goes to the spot, and sending it is offered. */
    fun show(lat: Double, lon: Double, within: Float?) {
        mine.offer(lat, lon, within)
        map()?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 16.0), 300)
    }

    /** Permission is the caller's business. With location switched off, the phone's switch for it is opened. */
    fun start() {
        stop()
        best = Float.MAX_VALUE
        later.postDelayed(giveUp, PATIENCE)
        if (!positions.start()) {
            later.removeCallbacks(giveUp)
            say(t("Location is off. Switch it on, then tap ◎ again.", "Aho uri harazimije. Hacane, wongere ukande ◎."))
            runCatching { activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        } else if (best == Float.MAX_VALUE) say(t("Finding you…", "Turagushaka…"))
    }

    fun stop() {
        later.removeCallbacks(giveUp)
        positions.stop()
    }
}
