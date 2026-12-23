package io.github.sphyserx.zapette

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * The views around a channel's page: top bar, loading screen, error panel and the full-screen area.
 * With an [account], the page is that account's sign-in and a hint replaces the loading screen.
 */
@SuppressLint("ViewConstructor")
class PlayerScreen(
    private val activity: Activity,
    private val channel: Channel,
    private val account: Account?,
    private val onRetry: () -> Unit,
) : FrameLayout(activity) {

    val web = WebView(activity).apply { setBackgroundColor(Color.BLACK) }
    val isShowingError: Boolean get() = errorPanel.isShown

    private val officialApp = officialAppButton()
    private val hint = account?.let { hintLine(it) }
    private val progress = loadingBar()
    private val errorText = activity.label("", 22f, lineSpacing = 1.25f).apply { gravity = Gravity.CENTER }
    private val errorPanel = errorPanel()
    private var tuning: View? = if (account == null) tuningScreen() else null
    private val fullscreen = FrameLayout(activity).apply {
        setBackgroundColor(Color.BLACK)
        visibility = View.GONE
        activity.hideSystemBarsAgain(this)
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(content(), fill())
        tuning?.let { addView(it, fill()) }
        addView(fullscreen, fill())
    }

    // ------------------------------------------------------------- changes

    /** Shows how far the page is, or hides the bar when [percent] is null. */
    fun showProgress(percent: Int?) {
        progress.visibility = if (percent == null) View.INVISIBLE else View.VISIBLE
        if (percent != null) progress.progress = percent
    }

    /** Takes the loading screen away. */
    fun showPage() {
        tuning?.let { removeView(it) }
        tuning = null
    }

    fun showError(message: String) {
        showPage()
        showProgress(null)
        officialApp.visibility = View.INVISIBLE // the panel has the same button, in full
        errorText.text = message
        errorPanel.setVisible(true)
    }

    fun hideError() {
        errorPanel.setVisible(false)
        if (account == null) officialApp.visibility = View.VISIBLE
    }

    fun showSignedIn() {
        hint?.setText(R.string.account_done)
        hint?.setTextColor(Palette.POSITIVE)
    }

    fun enterFullscreen(player: View) {
        showPage()
        fullscreen.addView(player, fill())
        fullscreen.setVisible(true)
    }

    fun exitFullscreen(player: View) {
        fullscreen.removeView(player)
        fullscreen.setVisible(false)
    }

    /** Detaches the page, which must happen before it is destroyed. */
    fun removePage() = (web.parent as? FrameLayout)?.removeView(web)

    // --------------------------------------------------------------- parts

    private fun content() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Palette.GROUND)
        addView(topBar(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        hint?.let { addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(3)))
        addView(FrameLayout(activity).apply {
            addView(web, fill())
            addView(errorPanel, fill())
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        activity.applySystemBarPadding(this, 0)
    }

    private fun topBar() = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Palette.GROUND)
        setPadding(context.dp(8), context.dp(6), context.dp(8), context.dp(6))
        addView(backButton())
        addView(context.label(account?.name ?: "${channel.number}  ${channel.name}", 20f, medium = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(officialApp)
    }

    private fun backButton(): TextView {
        val toChannels = account == null
        val label = if (toChannels) R.string.back_to_channels else R.string.accounts
        val description = if (toChannels) R.string.back_to_channels_description else R.string.back_to_accounts_description
        return activity.flatButton(activity.getString(label), R.drawable.ic_back) { activity.finish() }.apply {
            contentDescription = activity.getString(description)
        }
    }

    private fun officialAppButton(): TextView {
        // A shorter label on narrow screens, so the channel name stays readable.
        val wide = resources.configuration.screenWidthDp >= 600
        val label = if (wide) R.string.official_app else R.string.official_app_short
        return activity.flatButton(activity.getString(label), R.drawable.ic_open) { OfficialApp.open(activity, channel) }.apply {
            contentDescription = activity.getString(R.string.official_app_description, channel.name)
            // Signing in happens in this app's own session, so the official app is no help there.
            // The space stays reserved to keep the title centred.
            if (account != null) visibility = View.INVISIBLE
        }
    }

    private fun hintLine(account: Account) =
        activity.label(activity.getString(account.hint), 16f, Palette.TEXT_MUTED, lineSpacing = 1.15f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(context.dp(20), 0, context.dp(20), context.dp(12))
        }

    private fun loadingBar() = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressTintList = ColorStateList.valueOf(channel.color)
        progressBackgroundTintList = ColorStateList.valueOf(Palette.GROUND)
        setBackgroundColor(Palette.GROUND)
    }

    /** Shown like a TV changing channel, over the page, until the video fills the screen. */
    private fun tuningScreen() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.BLACK)
        isClickable = true // keeps touches off the page underneath
        val below = { LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(8) } }

        addView(TextView(context).apply {
            text = channel.number.toString()
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 72f)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            includeFontPadding = false
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(context.label(channel.name, 24f, medium = true).apply { gravity = Gravity.CENTER }, below())
        Guide.current.at(channel.guide, System.currentTimeMillis())?.let { programme ->
            addView(context.label(programme.title, 18f, Palette.TEXT_MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(context.dp(32), 0, context.dp(32), 0)
            }, below())
        }
        addView(ProgressBar(context).apply {
            indeterminateTintList = ColorStateList.valueOf(Palette.TEXT_MUTED)
        }, LinearLayout.LayoutParams(context.dp(32), context.dp(32)).apply { topMargin = context.dp(32) })
    }

    private fun errorPanel() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.GROUND)
        setPadding(context.dp(32), context.dp(32), context.dp(32), context.dp(32))
        visibility = View.GONE
        isClickable = true // keeps touches off the page underneath

        val button = { gap: Int -> LinearLayout.LayoutParams(context.dp(280), WRAP_CONTENT).apply { bottomMargin = context.dp(gap) } }
        addView(errorText, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = context.dp(24) })
        addView(context.textButton(context.getString(R.string.retry), filled = true, onClick = onRetry), button(12))
        addView(context.textButton(context.getString(R.string.open_official_app), filled = false) {
            OfficialApp.open(activity, channel)
        }, button(0))
    }

    private fun fill() = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
}
