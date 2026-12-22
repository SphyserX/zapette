package fr.tele.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One row per account: sign in once, and every channel of that group opens directly. */
class AccountsActivity : Activity() {
    private var channels: ChannelList? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = runCatching { ChannelStore.embedded(this) }.getOrNull()
        if (list == null) {
            finish()
            return
        }
        channels = list
    }

    /** Built again on each return, so the state follows the sign-in that was just made. */
    override fun onResume() {
        super.onResume()
        channels?.let { setContentView(buildContent(it)) }
    }

    private fun buildContent(list: ChannelList): ScrollView {
        val widthDp = resources.configuration.screenWidthDp
        val margin = dp(if (widthDp >= 600) 32 else 20)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        column.addView(textButton(getString(R.string.back_to_channels), filled = false, icon = R.drawable.ic_back) { finish() }.apply {
            contentDescription = getString(R.string.back_to_channels_description)
            background = pressable(android.graphics.Color.TRANSPARENT, dp(12).toFloat())
            setPadding(0, dp(10), dp(16), dp(10))
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        column.addView(TextView(this).apply {
            text = getString(R.string.accounts)
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        column.addView(TextView(this).apply {
            text = getString(R.string.accounts_intro)
            setTextColor(Palette.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setLineSpacing(0f, 1.2f)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(8)
            bottomMargin = dp(20)
        })

        for (account in Accounts.all) {
            val channels = Accounts.channels(list, account)
            if (channels.isEmpty()) continue
            column.addView(View(this).apply { setBackgroundColor(Palette.OUTLINE) },
                LinearLayout.LayoutParams(MATCH_PARENT, dp(1)))
            column.addView(row(account, channels), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        return ScrollView(this).apply {
            setBackgroundColor(Palette.GROUND)
            isFillViewport = true
            clipToPadding = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            // Rows stay readable on a tablet instead of stretching across the screen.
            val width = if (widthDp > 760) dp(696) else MATCH_PARENT
            addView(column, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
            applySystemBarPadding(this, margin)
        }
    }

    /** The state in words, with a mark when signed in: never by colour alone. */
    private fun status(signedIn: Boolean?) = TextView(this).apply {
        text = getString(when (signedIn) {
            true -> R.string.account_signed_in
            false -> R.string.account_signed_out
            null -> R.string.account_unknown
        })
        setTextColor(if (signedIn == true) Palette.POSITIVE else Palette.TEXT_MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL
        if (signedIn == true) {
            val mark = getDrawable(R.drawable.ic_check)?.mutate()?.apply {
                setTint(Palette.POSITIVE)
                setBounds(0, 0, dp(18), dp(18))
            }
            setCompoundDrawablesRelative(mark, null, null, null)
            compoundDrawablePadding = dp(6)
        }
    }

    private fun row(account: Account, channels: List<Channel>) = LinearLayout(this).apply {
        val signedIn = AccountStatus.get(context, account)
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(16), 0, dp(16))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = account.name
                setTextColor(Palette.TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(TextView(context).apply {
                text = channels.joinToString(", ") { it.name }
                setTextColor(Palette.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setLineSpacing(0f, 1.15f)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
            addView(status(signedIn), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(16) })
        addView(textButton(getString(if (signedIn == true) R.string.account_manage else R.string.sign_in), filled = false) {
            startActivity(Intent(context, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_ACCOUNT, account.domain))
        }.apply { contentDescription = getString(
                if (signedIn == true) R.string.account_manage_description else R.string.sign_in_description, account.name) })
    }
}
