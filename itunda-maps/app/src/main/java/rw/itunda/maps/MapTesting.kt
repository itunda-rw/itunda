package rw.itunda.maps

import android.graphics.PointF
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory

/* What the tests on a device ask of the map screen. */

internal fun MapActivity.listedForTest(spots: List<Spot>, words: String) = listed(spots, words)

internal fun MapActivity.whereAmIForTest() = toMe()

/** Whether "Send where I am" is on the screen; pressed if it is. */
internal fun MapActivity.sendMineForTest(): Boolean = mine.view.isShown.also { if (it) mine.view.performClick() }

internal fun MapActivity.tapFirstResultForTest() = nearby.tapFirst()

/** The pin's and the card's height on the screen. */
internal fun MapActivity.pinAndCardForTest() = onMap(map!!, view, sheet.view, carded()!!).let { it.first.y to it.second }

/** The camera padded at the bottom. */
internal fun MapActivity.padForTest(bottom: Int) {
    val now = map?.cameraPosition ?: return
    map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(now).padding(0.0, 0.0, 0.0, bottom.toDouble()).build()))
}

/** What is mid-screen, against the camera's target. */
internal fun MapActivity.middleAndTargetForTest() = map!!.let {
    it.projection.fromScreenLocation(PointF(view.width / 2f, view.height / 2f)) to it.cameraPosition.target!!
}

/** How far the camera's centre is pushed down. */
internal fun MapActivity.cameraTopForTest() = map?.cameraPosition?.padding?.getOrNull(1) ?: 0.0
