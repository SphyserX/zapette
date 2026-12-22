package fr.tele.app

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

/** Quiet strip under the header announcing a newer version, with one button to install it. */
class UpdateBanner(context: Context) : LinearLayout(context) {
    private val label = TextView(context).apply {
        setTextColor(Palette.TEXT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private var button: TextView? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(Palette.SURFACE, context.dp(14).toFloat(), context.dp(1), Palette.OUTLINE)
        setPadding(context.dp(18), context.dp(10), context.dp(10), context.dp(10))
        visibility = View.GONE
        addView(label, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = context.dp(12) })
        // Announce changes to screen readers.
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun showAvailable(release: Release, onUpdate: () -> Unit) =
        show(context.getString(R.string.update_available, release.version.toString()), context.getString(R.string.update_now), onUpdate)

    fun showFailed(onOpenPage: () -> Unit) =
        show(context.getString(R.string.update_failed), context.getString(R.string.update_open_page), onOpenPage)

    fun showMessage(text: String) = show(text, null, null)

    private fun show(text: String, action: String?, onClick: (() -> Unit)?) {
        label.text = text
        button?.let { removeView(it) }
        button = null
        if (action != null && onClick != null) {
            button = context.textButton(action, filled = true) { onClick() }.also { addView(it) }
        }
        visibility = View.VISIBLE
    }
}
