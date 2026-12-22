package fr.tele.app

import android.content.Context

/** Step 1: the channel list comes from the copy embedded in the APK (assets/channels.json). */
object ChannelStore {
    private var cached: ChannelList? = null

    fun embedded(context: Context): ChannelList {
        cached?.let { return it }
        val text = context.assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return ChannelParser.parse(text).also { cached = it }
    }
}
