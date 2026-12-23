package io.github.sphyserx.zapette

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView

/** Shared colours and sizes of the app's own chrome. The video page brings its own. */
object Palette {
    const val GROUND = 0xFF0E0F12.toInt()
    const val SURFACE = 0xFF1A1C22.toInt()
    const val TEXT = 0xFFFFFFFF.toInt()
    const val TEXT_MUTED = 0xFFB4B8C2.toInt() // 9.6:1 on GROUND
    const val OUTLINE = 0xFF3A3E48.toInt()
    const val POSITIVE = 0xFF7BD88F.toInt() // 11:1 on GROUND
    const val RIPPLE = 0x40FFFFFF
}

val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

fun Context.dp(value: Float): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

fun Context.dp(value: Int): Int = dp(value.toFloat())

fun rounded(color: Int, radiusPx: Float, strokePx: Int = 0, strokeColor: Int = Color.TRANSPARENT) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx
        if (strokePx > 0) setStroke(strokePx, strokeColor)
    }

/** Background with a touch ripple clipped to the same rounded shape. */
fun pressable(color: Int, radiusPx: Float, strokePx: Int = 0, strokeColor: Int = Color.TRANSPARENT) =
    RippleDrawable(
        ColorStateList.valueOf(Palette.RIPPLE),
        rounded(color, radiusPx, strokePx, strokeColor),
        rounded(Color.WHITE, radiusPx),
    )

/** Text in the app's own style. [size] is in sp, so it follows the system font size. */
fun Context.label(
    text: CharSequence,
    size: Float,
    color: Int = Palette.TEXT,
    medium: Boolean = false,
    lineSpacing: Float = 1f,
) = TextView(this).apply {
    this.text = text
    setTextColor(color)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    if (medium) typeface = MEDIUM
    if (lineSpacing != 1f) setLineSpacing(0f, lineSpacing)
}

/** A text button at least 48 dp high, as a TextView so it carries no platform styling. */
fun Context.textButton(label: String, filled: Boolean, icon: Int = 0, onClick: () -> Unit): TextView =
    label(label, 18f, if (filled) Palette.GROUND else Palette.TEXT, medium = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        minimumHeight = dp(48)
        setPadding(dp(20), dp(10), dp(20), dp(10))
        background = if (filled) {
            pressable(Palette.TEXT, dp(12f).toFloat())
        } else {
            pressable(Color.TRANSPARENT, dp(12f).toFloat(), dp(1), Palette.OUTLINE)
        }
        if (icon != 0) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            compoundDrawablePadding = dp(8)
            compoundDrawableTintList = ColorStateList.valueOf(currentTextColor)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

/** A button with an icon and no outline, for the bars at the top of a screen. */
fun Context.flatButton(label: String, icon: Int, onClick: () -> Unit): TextView =
    textButton(label, filled = false, icon, onClick).apply {
        background = pressable(Color.TRANSPARENT, dp(12).toFloat())
    }

/** A quiet box for a short message between the header and the list. */
fun Context.noticeBox() = rounded(Palette.SURFACE, dp(14).toFloat(), dp(1), Palette.OUTLINE)

/** A whole screen that scrolls, with [margin] pixels around [column] and clear of the system bars. */
fun Activity.scrollingScreen(column: View, margin: Int, width: Int = MATCH_PARENT) = ScrollView(this).apply {
    setBackgroundColor(Palette.GROUND)
    isFillViewport = true
    clipToPadding = false
    scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
    addView(column, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
    applySystemBarPadding(this, margin)
}

fun View.setVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}

fun Context.isOnline(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
