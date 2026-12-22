package fr.tele.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.TypedValue
import android.view.Gravity
import android.view.View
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

/** A text button at least 48 dp high, as a TextView so it carries no platform styling. */
fun Context.textButton(label: String, filled: Boolean, icon: Int = 0, onClick: () -> Unit): TextView =
    TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        gravity = Gravity.CENTER
        minHeight = dp(48)
        minimumHeight = dp(48)
        val h = dp(20)
        setPadding(h, dp(10), h, dp(10))
        setTextColor(if (filled) Palette.GROUND else Palette.TEXT)
        background = if (filled) {
            pressable(Palette.TEXT, dp(12f).toFloat())
        } else {
            pressable(Color.TRANSPARENT, dp(12f).toFloat(), dp(1), Palette.OUTLINE)
        }
        if (label.isEmpty()) {
            minWidth = dp(48)
            minimumWidth = dp(48)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        if (icon != 0) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            compoundDrawablePadding = if (label.isEmpty()) 0 else dp(8)
            compoundDrawableTintList = ColorStateList.valueOf(currentTextColor)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

fun View.setVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}

fun Context.isOnline(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
