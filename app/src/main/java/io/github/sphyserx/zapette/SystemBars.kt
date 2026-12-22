package io.github.sphyserx.zapette

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * Pads [view] so content stays clear of the status bar, navigation bar, display cutout and keyboard.
 * Needed because Android 15 draws apps edge to edge.
 */
fun Activity.applySystemBarPadding(view: View, extra: Int) {
    // Same edge-to-edge layout on every version, so the insets below mean the same thing.
    if (Build.VERSION.SDK_INT >= 30) {
        @Suppress("DEPRECATION") // still needed below Android 15, where edge to edge is not the default
        window.setDecorFitsSystemWindows(false)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = LEGACY_EDGE_TO_EDGE
    }
    view.setOnApplyWindowInsetsListener { v, insets ->
        val (l, t, r, b) = if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            )
            listOf(i.left, i.top, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            listOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
        v.setPadding(l + extra, t + extra, r + extra, b + extra)
        insets
    }
}

/** Hides the system bars for a full-screen video, or brings them back. A swipe shows them for a moment. */
fun Activity.setSystemBarsHidden(hidden: Boolean) {
    if (Build.VERSION.SDK_INT >= 30) {
        val controller = window.insetsController ?: return
        if (hidden) {
            controller.hide(WindowInsets.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsets.Type.systemBars())
        }
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (hidden) LEGACY_IMMERSIVE else LEGACY_EDGE_TO_EDGE
    }
}

// Before Android 11, the same two layouts are written as view flags.
@Suppress("DEPRECATION")
private const val LEGACY_EDGE_TO_EDGE = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN

@Suppress("DEPRECATION")
private const val LEGACY_IMMERSIVE = LEGACY_EDGE_TO_EDGE or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
    View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
