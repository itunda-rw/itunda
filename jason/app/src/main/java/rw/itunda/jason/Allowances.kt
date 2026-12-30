package rw.itunda.jason

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * The two things the phone has to allow for "time to leave" to be right and on time. Each is explained and
 * asked once, one per opening, and only after a way to an event has actually been worked out.
 */
fun askAllowance(activity: Activity) {
    if (!Leaving(activity).used()) return
    val asked = activity.getSharedPreferences("allowances", Context.MODE_PRIVATE)
    val korean = Manager(activity).jasonKorean()
    fun tr(en: String, ko: String) = if (korean) ko else en
    fun granted(name: String) = activity.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    fun explain(key: String, words: String, go: () -> Unit) {
        asked.edit().putBoolean(key, true).apply()
        AlertDialog.Builder(activity).setMessage(words)
            .setPositiveButton(tr("Allow", "허용할게")) { _, _ -> runCatching(go) }
            .setNegativeButton(tr("Not now", "나중에"), null)
            .show()
    }

    if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
        if (!asked.getBoolean("here", false)) explain(
            "here", tr("So I can say when to leave from where you are, may I see your location?", "지금 있는 곳에서 언제 나갈지 알려주려면 위치가 필요해."),
        ) { activity.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 2) }
        return
    }
    if (Build.VERSION.SDK_INT >= 29 && !granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) && !asked.getBoolean("always", false)) {
        explain(
            "always",
            tr(
                "To count from where you are while I'm closed, choose \"Allow all the time\" on the next screen. It stays on this phone.",
                "앱을 닫아도 지금 위치에서 계산하려면, 다음 화면에서 \"항상 허용\"을 골라줘. 위치는 이 폰 밖으로 나가지 않아.",
            ),
        ) { activity.requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 3) }
        return
    }
    val power = activity.getSystemService(PowerManager::class.java)
    if (!power.isIgnoringBatteryOptimizations(activity.packageName) && !asked.getBoolean("awake", false)) {
        explain(
            "awake", tr("So reminders aren't late, let me run without battery limits.", "알림이 늦지 않게, 배터리 제한 없이 움직이게 해줘."),
        ) { askToStayAwake(activity) }
    }
}

@SuppressLint("BatteryLife") // Not from a store, and late "time to leave" reminders are no use.
private fun askToStayAwake(activity: Activity) {
    activity.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${activity.packageName}")))
}
