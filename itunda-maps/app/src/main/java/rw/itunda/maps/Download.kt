package rw.itunda.maps

import android.app.Activity
import android.view.Gravity
import android.widget.FrameLayout

/** One button until the map is on the phone, showing how far the download has got. */
fun offerDownload(activity: Activity, looks: MapLooks, root: FrameLayout, done: () -> Unit) {
    val again = MapStore.hasOld(activity)
    val button = looks.pill("", 17f, looks.accent, looks.onAccent).apply {
        setPadding(looks.dp(24), looks.dp(16), looks.dp(24), looks.dp(16))
        gravity = Gravity.CENTER
    }
    root.addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { marginStart = looks.dp(24); marginEnd = looks.dp(24) })
    val tick = object : Runnable {
        override fun run() {
            if (activity.isDestroyed) return
            when (val state = MapStore.state(activity)) {
                MapStore.State.Missing -> button.text = if (again) t("Get the new map", "Kura ikarita nshya")
                // Said before the tap: this is a lot to take from a bundle of mobile data.
                else t(
                    "Download the map of Rwanda\n${MapStore.BYTES / 1_000_000} MB, once. Then it works without internet.\nUse Wi-Fi if you can.",
                    "Kura ikarita y'u Rwanda\nMB ${MapStore.BYTES / 1_000_000}, rimwe gusa. Hanyuma ikora nta interineti.\nKoresha Wi-Fi niba bishoboka.",
                )
                MapStore.State.Failed -> button.text = t("Try again. What has arrived is kept.", "Ongera ugerageze. Ibyamaze kuza birabitswe.")
                // Roaming data is never used, so a visitor on roaming has to be told what is being waited for.
                is MapStore.State.Running -> button.text = if (state.waiting) t("Waiting for Wi-Fi or mobile data\n(roaming is not used)", "Ndategereza Wi-Fi cyangwa data\n(roaming ntikoreshwa)")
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
        if (!MapStore.download(activity)) button.text = t("Free 800 MB first", "Banza usibe MB 800")
    }
    tick.run()
}
