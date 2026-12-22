package fr.tele.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.ceil

/** Home screen: a channel guide of 16:9 cards, in TNT order. */
class MainActivity : Activity() {

    private lateinit var updateBanner: UpdateBanner
    private var pendingRelease: Release? = null
    private var waitingForPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val channels = try {
            ChannelStore.embedded(this).visible
        } catch (e: InvalidChannelsException) {
            emptyList()
        }
        setContentView(buildContent(channels))
        Updater.check(this) { release -> showUpdate(release) }
    }

    override fun onResume() {
        super.onResume()
        // Back from the "install unknown apps" setting: carry on with the update.
        val release = pendingRelease
        if (waitingForPermission && release != null && !Updater.needsInstallPermission(this)) {
            waitingForPermission = false
            startUpdate(release)
        }
    }

    internal fun showUpdate(release: Release) {
        pendingRelease = release
        updateBanner.showAvailable(release) { startUpdate(release) }
    }

    private fun startUpdate(release: Release) {
        if (Updater.needsInstallPermission(this)) {
            waitingForPermission = true
            updateBanner.showMessage(getString(R.string.update_permission))
            runCatching { startActivity(Updater.installPermissionIntent(this)) }
            return
        }
        Updater.downloadAndInstall(this, release) { state ->
            when (state) {
                is Updater.State.Downloading -> updateBanner.showMessage(getString(R.string.update_downloading, state.percent))
                Updater.State.Installing -> updateBanner.showMessage(getString(R.string.update_installing))
                is Updater.State.Failed -> updateBanner.showFailed {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(state.release.pageUrl)))
                    }
                }
            }
        }
    }

    private fun buildContent(channels: List<Channel>): ScrollView {
        val widthDp = resources.configuration.screenWidthDp
        val margin = dp(if (widthDp >= 600) 32 else 20)

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(header(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = dp(24)
        })
        updateBanner = UpdateBanner(this)
        column.addView(updateBanner, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            bottomMargin = dp(24)
        })

        if (channels.isEmpty()) {
            column.addView(TextView(this).apply {
                text = getString(R.string.channels_error)
                setTextColor(Palette.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            })
        } else {
            column.addView(grid(channels, widthDp))
        }

        return ScrollView(this).apply {
            setBackgroundColor(Palette.GROUND)
            isFillViewport = true
            clipToPadding = false
            scrollBarStyle = android.view.View.SCROLLBARS_OUTSIDE_OVERLAY
            addView(column, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            applySystemBarPadding(this, margin)
        }
    }

    /** App name on the left, accounts and the time on the right, as on a TV guide. */
    private fun header() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(TextView(context).apply {
            text = getString(R.string.app_name)
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = -0.01f
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(textButton(getString(R.string.accounts), filled = false) {
            startActivity(Intent(context, AccountsActivity::class.java))
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(16) })
        addView(TextClock(context).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            setTextColor(Palette.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
        })
    }

    private fun grid(channels: List<Channel>, widthDp: Int): LinearLayout {
        // About 260 dp per card: 2 columns on a phone, 3 to 5 on a tablet.
        val columns = (widthDp / 260).coerceIn(2, 5)
        val rows = ceil(channels.size / columns.toDouble()).toInt()
        val gap = dp(16)
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (r in 0 until rows) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until columns) {
                val index = r * columns + c
                val lp = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (c > 0) marginStart = gap }
                row.addView(if (index < channels.size) card(channels[index]) else FrameLayout(this), lp)
            }
            grid.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (r > 0) topMargin = gap
            })
        }
        return grid
    }

    private fun card(channel: Channel): FrameLayout {
        val card = AspectFrame(this).apply {
            background = pressable(channel.color, dp(14).toFloat())
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.tile_description, channel.number, channel.name)
            setOnClickListener { open(channel) }
            setPadding(dp(14), dp(10), dp(14), dp(12))
        }
        card.addView(TextView(this).apply {
            text = channel.number.toString()
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            importantForAccessibility = TextView.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START))
        card.addView(TextView(this).apply {
            text = channel.name
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            importantForAccessibility = TextView.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
        if (channel.mode == ChannelMode.EXTERNAL) {
            card.addView(android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_open)
                imageTintList = android.content.res.ColorStateList.valueOf(Palette.TEXT)
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP or Gravity.END))
        }
        return card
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

/** A FrameLayout whose height follows its width at 16:9, like a TV picture. */
class AspectFrame(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = width * 9 / 16
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
    }
}
