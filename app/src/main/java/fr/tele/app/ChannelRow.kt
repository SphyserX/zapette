package fr.tele.app

import android.content.Context
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One line of the guide: a preview of what is on, the channel, the programme and how far it is. */
class ChannelRow(context: Context, val channel: Channel, onOpen: () -> Unit) : LinearLayout(context) {
    private val picture = FaceCropImageView(context).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val title = text(16f, Palette.TEXT_MUTED).apply { maxLines = 2 }
    private val until = text(14f, Palette.TEXT_MUTED).apply { fontFeatureSettings = "tnum" }
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressDrawable = context.getDrawable(R.drawable.progress_programme)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val timing = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(progress, LayoutParams(0, context.dp(4), 1f))
        addView(until, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(10) })
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.TOP // pictures and names line up across a tablet's columns
        background = pressable(Palette.GROUND, context.dp(16).toFloat())
        isClickable = true
        isFocusable = true
        setOnClickListener { onOpen() }
        val p = context.dp(8)
        setPadding(p, p, p, p)
        addView(preview(), LayoutParams(context.dp(128), context.dp(72)))
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(text(18f, Palette.TEXT).apply {
                    text = channel.name
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    maxLines = 1
                }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                if (channel.mode == ChannelMode.EXTERNAL) addView(text(14f, Palette.TEXT_MUTED).apply {
                    text = context.getString(R.string.official_app)
                    maxLines = 1
                }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(10) })
            })
            addView(title, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(timing, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
        }, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(14) })
        bind(null, 0)
    }

    /** The channel's colour and number, with the programme's picture beside the number once it is there. */
    private fun preview() = FrameLayout(context).apply {
        setBackgroundColor(channel.color)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, context.dp(12).toFloat())
        }
        clipToOutline = true
        addView(picture, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(TextView(context).apply {
            text = channel.number.toString()
            setTextColor(Palette.TEXT)
            // Sized in dp: the number lives in a box of fixed size, its text twin is the channel name.
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24f)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            gravity = Gravity.CENTER
            setBackgroundColor(channel.color)
            minWidth = context.dp(40)
            setPadding(context.dp(6), 0, context.dp(6), 0)
        }, FrameLayout.LayoutParams(WRAP_CONTENT, context.dp(36), Gravity.BOTTOM or Gravity.START))
    }

    /** Shows [programme], or the channel alone when the guide has nothing for it. */
    fun bind(programme: Programme?, now: Long) {
        Previews.into(picture, programme?.image)
        title.setVisible(programme != null)
        timing.setVisible(programme != null)
        val description = if (programme == null) {
            context.getString(R.string.tile_description, channel.number, channel.name)
        } else {
            val end = TIME.format(Instant.ofEpochMilli(programme.end).atZone(ZoneId.systemDefault()))
            title.text = programme.title
            until.text = end
            progress.progress = (programme.progress(now) * 1000).toInt()
            context.getString(R.string.row_description, channel.name, channel.number, programme.title, end)
        }
        contentDescription = if (channel.mode == ChannelMode.EXTERNAL) {
            description + ", " + context.getString(R.string.opens_official_app)
        } else {
            description
        }
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        ellipsize = android.text.TextUtils.TruncateAt.END
        setLineSpacing(0f, 1.05f)
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/** Fills its box like CENTER_CROP, but nearer the top of tall pictures: that is where the faces are. */
private class FaceCropImageView(context: Context) : ImageView(context) {
    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        fit()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fit()
    }

    private fun fit() {
        val d = drawable ?: return
        if (width == 0 || height == 0 || d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return
        val scale = maxOf(width / d.intrinsicWidth.toFloat(), height / d.intrinsicHeight.toFloat())
        imageMatrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((width - d.intrinsicWidth * scale) / 2, (height - d.intrinsicHeight * scale) * 0.2f)
        }
    }
}
