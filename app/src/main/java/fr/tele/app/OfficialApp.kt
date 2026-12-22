package fr.tele.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Opens a channel in its official app, or in the browser when the app is not installed. */
object OfficialApp {
    fun open(context: Context, channel: Channel) {
        val pm = context.packageManager
        val launch = channel.packageName?.let { pm.getLaunchIntentForPackage(it) }
        val intent = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(channel.url))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.open_failed, Toast.LENGTH_LONG).show()
        }
    }

    fun isInstalled(context: Context, channel: Channel): Boolean =
        channel.packageName?.let { context.packageManager.getLaunchIntentForPackage(it) != null } ?: false
}
