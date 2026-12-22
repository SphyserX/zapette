package fr.tele.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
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

        column.addView(flatButton(getString(R.string.back_to_channels), R.drawable.ic_back) { finish() }.apply {
            contentDescription = getString(R.string.back_to_channels_description)
            setPadding(0, dp(10), dp(16), dp(10))
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        column.addView(label(getString(R.string.accounts), 28f, medium = true).apply {
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        val intro = label(getString(R.string.accounts_intro), 17f, Palette.TEXT_MUTED, lineSpacing = 1.2f)
        column.addView(intro, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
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

        // Rows stay readable on a tablet instead of stretching across the screen.
        return scrollingScreen(column, margin, width = if (widthDp > 760) dp(696) else MATCH_PARENT)
    }

    private fun row(account: Account, channels: List<Channel>) = LinearLayout(this).apply {
        val signedIn = AccountStatus.get(context, account)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(16), 0, dp(16))
        addView(description(account, channels, signedIn), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(16) })
        addView(signInButton(account, signedIn == true))
    }

    private fun description(account: Account, channels: List<Channel>, signedIn: Boolean?) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val names = label(channels.joinToString(", ") { it.name }, 16f, Palette.TEXT_MUTED, lineSpacing = 1.15f)
        addView(label(account.name, 20f, medium = true))
        addView(names, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        addView(status(signedIn), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    /** The state in words, with a mark when signed in: never by colour alone. */
    private fun status(signedIn: Boolean?): TextView {
        if (signedIn != true) {
            val text = if (signedIn == false) R.string.account_signed_out else R.string.account_unknown
            return label(getString(text), 16f, Palette.TEXT_MUTED, medium = true)
        }
        return label(getString(R.string.account_signed_in), 16f, Palette.POSITIVE, medium = true).apply {
            gravity = Gravity.CENTER_VERTICAL
            val mark = getDrawable(R.drawable.ic_check)?.mutate()?.apply {
                setTint(Palette.POSITIVE)
                setBounds(0, 0, dp(18), dp(18))
            }
            setCompoundDrawablesRelative(mark, null, null, null)
            compoundDrawablePadding = dp(6)
        }
    }

    private fun signInButton(account: Account, signedIn: Boolean): TextView {
        val label = if (signedIn) R.string.account_manage else R.string.sign_in
        val description = if (signedIn) R.string.account_manage_description else R.string.sign_in_description
        return textButton(getString(label), filled = false) {
            startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_ACCOUNT, account.domain))
        }.apply { contentDescription = getString(description, account.name) }
    }
}
