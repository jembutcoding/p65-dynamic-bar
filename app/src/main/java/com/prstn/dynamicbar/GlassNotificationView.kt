package com.prstn.dynamicbar

import android.content.Context
import android.graphics.Color
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

data class GlassPreset(val label: String, val top: Int, val middle: Int, val bottom: Int, val accent: Int)
object GlassThemes {
    val presets = listOf(
        GlassPreset("Classic Glass", 0x25303B, 0x0F161E, 0x090E16, 0x8BF5D7),
        GlassPreset("Crystal Clear", 0x4B6576, 0x293C49, 0x172B36, 0xC9F5FF),
        GlassPreset("Dark Obsidian", 0x282B36, 0x161821, 0x080A10, 0xC7CADD),
        GlassPreset("Neon Cyber", 0x26365D, 0x1B2442, 0x101321, 0x44F5FF),
        GlassPreset("Ocean Glass", 0x24517C, 0x173A58, 0x102133, 0x92D0FF),
        GlassPreset("Aurora Glass", 0x49376C, 0x292F50, 0x201830, 0xE9B6FF),
        GlassPreset("Rose Glass", 0x623D55, 0x432638, 0x291824, 0xFFB8DF),
        GlassPreset("Golden Luxury", 0x584223, 0x3A2C1C, 0x211A13, 0xFFE0A0)
    )
}
/** Shared by the real system overlay and the settings preview. */
class GlassNotificationView(
    context: Context,
    private val appType: String,
    appName: String,
    sender: String,
    message: String,
    appearance: GlassAppearance,
    icon: Drawable? = null,
    onOpen: ((View) -> Unit)? = null,
    onClose: ((View) -> Unit)? = null
) : LinearLayout(context) {
    private val prefs = context.getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE)
    private val textScale = Performance.textScale(prefs)
    private var accent = appearance.accent(appType)
    private var appLabel: TextView? = null
    private val iconDark = Color.parseColor(if (appType == "IG") "#493148" else "#173E39")

    init {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val compact = Performance.height(prefs) <= 58
        setPadding(dp(10), dp(if(compact) 5 else 8), dp(7), dp(if(compact) 5 else 8))
        minimumHeight = dp(Performance.height(prefs))
        elevation = dp(if (Performance.eco(prefs, context)) 0 else 5).toFloat()
        updateAppearance(appearance)

        val avatarBg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(155, Color.red(accent), Color.green(accent), Color.blue(accent)), iconDark)
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(1), Color.argb(100, 245, 255, 255))
        }
        val avatar: View = if (icon != null) ImageView(context).apply {
            background = avatarBg
            val inset = dp(if(Performance.icon(prefs) < 34) 4 else 7)
            setPadding(inset,inset,inset,inset)
            setImageDrawable(icon.constantState?.newDrawable()?.mutate() ?: icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = appName
        } else TextView(context).apply {
            text = appType
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = avatarBg
        }
        addView(avatar, LinearLayout.LayoutParams(dp(Performance.icon(prefs)), dp(Performance.icon(prefs))))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), 0, dp(3), 0)
        }
        val nameLabel = label(appName, 11f, accent, true)
        appLabel = nameLabel
        content.addView(nameLabel)
        content.addView(label(sender, 15f, Color.WHITE, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        if (message.isNotBlank()) {
            content.addView(label(message, 13f, Color.parseColor("#E0E8F0"), false).apply {
                maxLines = if (Performance.height(prefs) <= 58) 1 else 2
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }
        addView(content, LinearLayout.LayoutParams(0, -2, 1f))

        val close = TextView(context).apply {
            text = "×"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#D6E5EF"))
            contentDescription = if (onClose != null) "Tutup notifikasi" else null
            if (onClose != null) {
                setOnClickListener { onClose(this@GlassNotificationView) }
            }
        }
        if (onClose != null) addView(close, LinearLayout.LayoutParams(dp(40), dp(44)))
        if (onOpen != null) setOnClickListener { onOpen(this) }
    }

    fun updateAppearance(appearance: GlassAppearance) {
        accent = appearance.accent(appType)
        appLabel?.setTextColor(accent)
        background = LiquidGlassDrawable(resources.displayMetrics.density, accent, appearance, Performance.radius(prefs).toFloat())
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        text = value
        textSize = size * textScale
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        setShadowLayer(dp(1).toFloat(), 0f, dp(1).toFloat(), Color.argb(145, 0, 0, 0))
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
