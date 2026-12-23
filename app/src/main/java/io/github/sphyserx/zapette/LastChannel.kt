package io.github.sphyserx.zapette

import android.content.Context

/** The last channel whose video filled the screen, kept on this device only. */
object LastChannel {
    private const val PREFS = "player"
    private const val KEY = "last_channel"

    fun set(context: Context, id: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, id).apply()

    /** The channel to offer again, or null when none was watched or it is no longer in [channels]. */
    fun find(context: Context, channels: List<Channel>): Channel? {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        return channels.firstOrNull { it.id == id && it.mode == ChannelMode.WEBVIEW }
    }
}
