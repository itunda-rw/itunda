package rw.itunda.maps

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue

/** The real download, from the release, the way a phone does it. */
internal fun downloaded(context: Context) {
    // A slow emulator's own home screen can stop answering, and its box then lies over the app under test.
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    listOf("settings put global hide_error_dialogs 1", "am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS").forEach { command ->
        automation.executeShellCommand(command).use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }
    // What a new phone shows before there is any map.
    if (MapStore.state(context) == MapStore.State.Missing) ActivityScenario.launch(MapActivity::class.java).use {
        Thread.sleep(3_000)
        shot("first-run")
    }
    val started = System.currentTimeMillis()
    while (!MapStore.ready(context)) {
        val state = MapStore.state(context)
        // The map may still be being published on the first ever run.
        if (state == MapStore.State.Missing || state == MapStore.State.Failed) {
            assertTrue("no room for the map", MapStore.download(context))
            Thread.sleep(10_000)
        }
        assertTrue("map download too slow: $state", System.currentTimeMillis() - started < 900_000)
        Thread.sleep(2_000)
    }
}

internal fun shot(name: String) {
    Thread.sleep(3_000)
    val full = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
    val small = Bitmap.createScaledBitmap(full, 420, full.height * 420 / full.width, true)
    val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("MapsShot", "$name $i $part") }
}

/** Presses whatever shows these words, or the nearest thing around them that can be pressed. */
internal fun press(root: android.view.View, words: String): Boolean {
    if (!root.isShown) return false
    if (root is android.widget.TextView && root.text.toString().trim().endsWith(words)) {
        var at: android.view.View? = root
        while (at != null && !at.hasOnClickListeners()) at = at.parent as? android.view.View
        return at?.performClick() == true
    }
    return root is android.view.ViewGroup && (0 until root.childCount).any { press(root.getChildAt(it), words) }
}
