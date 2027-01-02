package rw.itunda.maps

import android.content.Context
import android.content.Intent
import android.net.Uri

/*
 * What this map does not have and Google does: pictures from the street, and traffic. Google's terms do not let
 * its content be copied into another map, so these only open Google Maps, through its public links (no key).
 */

/** Where Google's cars have been: Kigali, and the towns of Byumba and Nyagatare. */
internal fun streetViewLikely(lat: Double, lon: Double) =
    Fares.inKigali(lat, lon) || lat in -1.61..-1.55 && lon in 30.04..30.09 || lat in -1.32..-1.27 && lon in 30.30..30.35

internal fun streetViewUrl(lat: Double, lon: Double) = "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=$lat,$lon"

internal fun trafficUrl(from: Pair<Double, Double>, to: Pair<Double, Double>) =
    "https://www.google.com/maps/dir/?api=1&origin=${from.first},${from.second}&destination=${to.first},${to.second}&travelmode=driving"

internal fun openLink(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
