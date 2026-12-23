package io.github.sphyserx.zapette

import android.annotation.SuppressLint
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

/**
 * Hides the system bars for a full-screen video, or brings them back. Under gesture navigation, Back works at the
 * first swipe although the bars are hidden. A swipe from the top or bottom shows them: see [hideSystemBarsAgain].
 */
@SuppressLint("InlinedApi") // BEHAVIOR_DEFAULT is the same number as Android 11's BEHAVIOR_SHOW_BARS_BY_SWIPE
fun Activity.setSystemBarsHidden(hidden: Boolean) {
    if (Build.VERSION.SDK_INT >= 30) {
        val controller = window.insetsController ?: return
        if (hidden) {
            controller.hide(WindowInsets.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_DEFAULT
        } else {
            controller.show(WindowInsets.Type.systemBars())
        }
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (hidden) LEGACY_IMMERSIVE else LEGACY_EDGE_TO_EDGE
    }
}

/** Hides the bars again a moment after a swipe brought them over [video]. Older versions do it by themselves. */
fun Activity.hideSystemBarsAgain(video: View) {
    if (Build.VERSION.SDK_INT < 30) return
    val hide = Runnable { if (video.isShown) setSystemBarsHidden(true) }
    video.setOnApplyWindowInsetsListener { _, insets ->
        video.removeCallbacks(hide)
        val shown = insets.isVisible(WindowInsets.Type.statusBars()) || insets.isVisible(WindowInsets.Type.navigationBars())
        if (shown) video.postDelayed(hide, BARS_SHOWN_MS)
        insets
    }
}

private const val BARS_SHOWN_MS = 3000L

// Before Android 11, the same two layouts are written as view flags.
@Suppress("DEPRECATION")
private const val LEGACY_EDGE_TO_EDGE = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN

@Suppress("DEPRECATION")
private const val LEGACY_IMMERSIVE = LEGACY_EDGE_TO_EDGE or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
    View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
