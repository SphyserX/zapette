package io.github.sphyserx.zapette

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView

/** Home screen: what is on now on every channel, in TNT order. */
class MainActivity : Activity() {

    private lateinit var updateBanner: UpdateBanner
    private var pendingRelease: Release? = null
    private var waitingForPermission = false
    private var installing = false
    private val rows = ArrayList<ChannelRow>()
    private lateinit var resumeSlot: FrameLayout
    private var resume: ChannelRow? = null
    private lateinit var listSlot: FrameLayout
    private var shown: List<Channel>? = null
    private lateinit var offline: TextView
    private val clock = Handler(Looper.getMainLooper())
    private val everyMinute = object : Runnable {
        override fun run() {
            showChannels()
            showResume()
            showProgrammes()
            offline.setVisible(!isOnline())
            // The screen may have been closed by the time the list arrives.
            ChannelStore.refresh(this@MainActivity) { if (!isDestroyed && showChannels()) { showResume(); showProgrammes() } }
            Guide.load(this@MainActivity) { showProgrammes() }
            clock.postDelayed(this, 60_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildContent())
        showChannels()
        Updater.check(this) { release -> showUpdate(release) }
    }

    override fun onPause() {
        clock.removeCallbacks(everyMinute)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        everyMinute.run()
        // Back from the "install unknown apps" setting: carry on with the update.
        val release = pendingRelease
        if (waitingForPermission && release != null && !Updater.needsInstallPermission(this)) {
            waitingForPermission = false
            startUpdate(release)
        }
        // Back from Android's installation window with this version still running: offer the update again.
        if (installing && release != null) showUpdate(release)
    }

    internal fun showUpdate(release: Release) {
        pendingRelease = release
        installing = false
        updateBanner.showAvailable(release) { startUpdate(release) }
    }

    private fun startUpdate(release: Release) {
        if (Updater.needsInstallPermission(this)) {
            waitingForPermission = true
            updateBanner.showMessage(getString(R.string.update_permission))
            val _ = runCatching { startActivity(Updater.installPermissionIntent(this)) }
            return
        }
        Updater.downloadAndInstall(this, release) { showUpdateState(release, it) }
    }

    internal fun showUpdateState(release: Release, state: Updater.State) {
        when (state) {
            is Updater.State.Downloading -> updateBanner.showMessage(getString(R.string.update_downloading, state.percent))
            Updater.State.Installing -> {
                installing = true
                updateBanner.showMessage(getString(R.string.update_installing))
            }
            is Updater.State.Failed -> {
                installing = false
                updateBanner.showFailed {
                    val _ = runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(release.pageUrl)))
                    }
                }
            }
        }
    }

    /**
     * Puts the current channel list on screen, in place: the page stays where it was scrolled and the notices stay.
     * Returns false when that list is already shown.
     */
    private fun showChannels(): Boolean {
        val channels = runCatching { ChannelStore.current(this).visible }.getOrDefault(emptyList())
        if (channels == shown) return false
        shown = channels
        rows.clear()
        listSlot.removeAllViews()
        listSlot.addView(
            if (channels.isEmpty()) label(getString(R.string.channels_error), 18f, Palette.TEXT_MUTED)
            else guide(channels)
        )
        return true
    }

    /** The last channel watched, above the list. Follows the channel list, and what was watched since. */
    private fun showResume() {
        val channel = LastChannel.find(this, shown.orEmpty())
        if (channel == resume?.channel) return
        resume = channel?.let { ChannelRow(this, it, resume = true) { open(it) } }
        resumeSlot.removeAllViews()
        resume?.let { resumeSlot.addView(line(listOf(it), columns())) }
        resumeSlot.setVisible(resume != null)
    }

    private fun buildContent(): ScrollView {
        val widthDp = resources.configuration.screenWidthDp
        val margin = dp(if (widthDp >= 600) 24 else 12)

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(header(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })
        offline = label(getString(R.string.offline_home), 17f).apply {
            background = noticeBox()
            setPadding(dp(18), dp(14), dp(18), dp(14))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        column.addView(offline, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(8), 0, dp(8), dp(12)) })
        updateBanner = UpdateBanner(this)
        column.addView(updateBanner, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(dp(8), 0, dp(8), dp(12))
        })

        resumeSlot = FrameLayout(this).apply { visibility = View.GONE }
        column.addView(resumeSlot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        listSlot = FrameLayout(this)
        column.addView(listSlot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        return scrollingScreen(column, margin)
    }

    /** The time, as on a TV guide, and the accounts. */
    private fun header() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), 0, dp(8), 0)
        addView(TextClock(context).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = MEDIUM
            fontFeatureSettings = "tnum"
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(textButton(getString(R.string.accounts), filled = false) {
            startActivity(Intent(context, AccountsActivity::class.java))
        })
    }

    /** The guide in TNT order: one column on a phone, two or three on a tablet. */
    private fun guide(channels: List<Channel>): LinearLayout {
        val columns = columns()
        val guide = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (some in channels.chunked(columns)) {
            val row = line(some.map { ChannelRow(this, it) { open(it) }.also(rows::add) }, columns)
            guide.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
        return guide
    }

    private fun columns() = (resources.configuration.screenWidthDp / 400).coerceIn(1, 3)

    /** Puts [items] side by side in [columns] columns of equal width, the last ones left empty when there are fewer. */
    private fun line(items: List<View>, columns: Int) = LinearLayout(this).apply {
        isBaselineAligned = false
        for (c in 0 until columns) {
            val lp = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (c > 0) marginStart = dp(16) }
            addView(items.getOrNull(c) ?: View(context), lp)
        }
    }

    /** Matches the lines with the time: programme, progress and picture. */
    internal fun showProgrammes(now: Long = System.currentTimeMillis(), data: GuideData = Guide.current) {
        for (row in rows + listOfNotNull(resume)) row.bind(data.at(row.channel.guide, now), now)
    }

    private fun open(channel: Channel) {
        when (channel.mode) {
            ChannelMode.EXTERNAL -> OfficialApp.open(this, channel)
            ChannelMode.WEBVIEW -> startActivity(
                Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channel.id)
            )
        }
    }
}
