package rw.itunda.maps

import android.app.Activity
import android.view.Gravity
import android.widget.FrameLayout

/** One button until the map is on the phone, showing how far the download has got. */
fun offerDownload(activity: Activity, looks: MapLooks, root: FrameLayout, done: () -> Unit) {
    val again = MapStore.hasOld(activity)
    val button = looks.pill("", 17f, looks.accent, looks.onAccent).apply { setPadding(looks.dp(24), looks.dp(16), looks.dp(24), looks.dp(16)) }
    root.addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
    val tick = object : Runnable {
        override fun run() {
            if (activity.isDestroyed) return
            when (val state = MapStore.state(activity)) {
                MapStore.State.Missing -> button.text = if (again) t("Get the new map", "Kura ikarita nshya")
                else t("Download the map of Rwanda", "Kura ikarita y'u Rwanda")
                MapStore.State.Failed -> button.text = t("Try again", "Ongera ugerageze")
                is MapStore.State.Running -> button.text = if (state.waiting) t("Waiting for internet", "Ndategereza interineti")
                else t("Downloading", "Biramanuka") + " ${state.done / 1_000_000} / ${state.total / 1_000_000} MB"
                MapStore.State.Ready -> {
                    root.removeView(button)
                    done()
                    return
                }
            }
            button.postDelayed(this, 1_000)
        }
    }
    button.setOnClickListener {
        if (MapStore.state(activity) is MapStore.State.Running) return@setOnClickListener
        if (!MapStore.download(activity)) button.text = t("Free 600 MB first", "Banza usibe MB 600")
    }
    tick.run()
}
