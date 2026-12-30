package rw.itunda.maps

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * Keeps a screen's content clear of the status bar, the navigation bar, the camera cutout and the keyboard.
 * Android 15 and up draw every window behind them, so each screen has to make the room itself. [root]'s
 * own padding is kept, its background shows behind the bars, and the bars' icons are made to suit [ground].
 */
@Suppress("DEPRECATION") // The bar colours still count before Android 15.
fun keepClearOfBars(window: Window, root: View, ground: Int, light: Boolean) {
    // Behind the bars the window itself can show through: it must be the same colour, or a dark map gets pale strips.
    window.setBackgroundDrawable(ColorDrawable(ground))
    window.statusBarColor = ground
    window.navigationBarColor = ground
    if (Build.VERSION.SDK_INT < 30) {
        root.fitsSystemWindows = true
        if (light) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        return
    }
    window.setDecorFitsSystemWindows(false)
    val icons = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
    window.insetsController?.setSystemBarsAppearance(if (light) icons else 0, icons)
    val own = intArrayOf(root.paddingLeft, root.paddingTop, root.paddingRight, root.paddingBottom)
    root.setOnApplyWindowInsetsListener { view, insets ->
        val taken = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        view.setPadding(own[0] + taken.left, own[1] + taken.top, own[2] + taken.right, own[3] + taken.bottom)
        WindowInsets.CONSUMED
    }
    root.requestApplyInsets()
}
