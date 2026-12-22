package fr.tele.app

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.WindowInsets

/** Step 1: the channel list comes from the copy embedded in the APK (assets/channels.json). */
object ChannelStore {
    private var cached: ChannelList? = null

    fun embedded(context: Context): ChannelList {
        cached?.let { return it }
        val text = context.assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return ChannelParser.parse(text).also { cached = it }
    }
}

/**
 * Pads [view] so content stays clear of the status bar, navigation bar, display cutout and keyboard.
 * Needed because Android 15 draws apps edge to edge.
 */
fun Activity.applySystemBarPadding(view: View, extra: Int) {
    // Same edge-to-edge layout on every version, so the insets below mean the same thing.
    if (android.os.Build.VERSION.SDK_INT >= 30) {
        @Suppress("DEPRECATION") // still needed below Android 15, where edge to edge is not the default
        window.setDecorFitsSystemWindows(false)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    }
    view.setOnApplyWindowInsetsListener { v, insets ->
        val (l, t, r, b) = if (android.os.Build.VERSION.SDK_INT >= 30) {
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
