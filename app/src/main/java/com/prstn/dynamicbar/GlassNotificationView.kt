package com.prstn.dynamicbar

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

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
data class GlassAppearance(val opacity: Int, val shine: Int, val theme: Int = 0, val customColor: Int? = null) {
    val preset: GlassPreset get() = GlassThemes.presets[theme.coerceIn(0, GlassThemes.presets.lastIndex)]
    fun accent(appType: String): Int {
        val color = customColor ?: if (theme == 0) when(appType) {
            "IG" -> 0xFFB8E2
            "WA" -> 0x8BF5D7
            "TG" -> 0x90D8FF
            else -> 0xC7E5FF
        } else preset.accent
        // Brighten very dark custom accents for text contrast.
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
        return Color.rgb((r * 0.65f + 255 * 0.35f).toInt(), (g * 0.65f + 255 * 0.35f).toInt(), (b * 0.65f + 255 * 0.35f).toInt())
    }
    companion object {
        const val KEY_OPACITY = "glass_opacity"
        const val KEY_SHINE = "glass_shine"
        const val KEY_THEME = "glass_theme"
        const val KEY_COLOR = "glass_custom_color"
        const val DEFAULT_OPACITY = 84
        const val DEFAULT_SHINE = 72
        const val MIN_OPACITY = 76

        fun load(prefs: SharedPreferences) = GlassAppearance(
            prefs.getInt(KEY_OPACITY, DEFAULT_OPACITY).coerceIn(MIN_OPACITY, 100),
            prefs.getInt(KEY_SHINE, DEFAULT_SHINE).coerceIn(0, 100),
            prefs.getInt(KEY_THEME, 0).coerceIn(0, GlassThemes.presets.lastIndex),
            if (prefs.contains(KEY_COLOR)) prefs.getInt(KEY_COLOR, 0) else null
        )
    }
}

/**
 * Lightweight glass approximation for a WindowManager overlay.
 * Layers use cached shaders, no screen capture, no full-screen blur, no bitmap allocation.
 */
class LiquidGlassDrawable(
    private val density: Float,
    private val accent: Int,
    private val appearance: GlassAppearance
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()
    private val edge = RectF()
    private var corner = 0f
    private var baseShader: Shader? = null
    private var shineShader: Shader? = null
    private var tintShader: Shader? = null
    private var rimShader: Shader? = null
    private var drawableAlpha = 255

    private fun lit(value: Int): Int = (value * appearance.shine.coerceIn(0, 100) / 100f).roundToInt()
    private fun accentAlpha(value: Int) = Color.argb(value, Color.red(accent), Color.green(accent), Color.blue(accent))

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.isEmpty) {
            area.setEmpty()
            return
        }

        area.set(bounds)
        area.inset(0.6f * density, 0.6f * density)
        if (area.width() <= 0f || area.height() <= 0f) {
            area.setEmpty()
            return
        }
        edge.set(area)
        edge.inset(density, density)
        corner = minOf(32f * density, area.height() / 2f)

        val a = (appearance.opacity.coerceIn(GlassAppearance.MIN_OPACITY, 100) * 255 / 100f).roundToInt()
        // Charcoal glass remains readable even against a white background.
        baseShader = LinearGradient(
            area.left, area.top, area.right * 0.78f + area.left * 0.22f, area.bottom,
            intArrayOf((a shl 24) or appearance.preset.top, (a shl 24) or appearance.preset.middle, (a shl 24) or appearance.preset.bottom),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        // Bright top-left highlight and an app-colored glow toward the bottom-right.
        shineShader = RadialGradient(
            area.left + area.width() * 0.20f, area.top - area.height() * 0.22f,
            maxOf(area.width() * 0.72f, 1f),
            intArrayOf(Color.argb(lit(48), 237, 249, 255), Color.argb(lit(12), 211, 234, 255), 0x00D3EAFF),
            floatArrayOf(0f, 0.44f, 1f), Shader.TileMode.CLAMP
        )
        tintShader = RadialGradient(
            area.right, area.bottom + area.height() * 0.15f,
            maxOf(area.width() * 0.55f, 1f),
            intArrayOf(accentAlpha(lit(44)), accentAlpha(lit(15)), accentAlpha(0)),
            floatArrayOf(0f, 0.50f, 1f), Shader.TileMode.CLAMP
        )
        rimShader = LinearGradient(
            area.left, area.top, area.right, area.bottom,
            intArrayOf(
                Color.argb(52 + lit(145), 235, 248, 255),
                Color.argb(28 + lit(60), 220, 235, 248),
                accentAlpha(28 + lit(75)),
                Color.argb(22 + lit(40), 222, 245, 255)
            ),
            floatArrayOf(0f, 0.29f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (area.width() <= 0f || area.height() <= 0f || baseShader == null) return
        val saved = if (drawableAlpha == 255) canvas.save()
            else canvas.saveLayerAlpha(area, drawableAlpha)
        paint.style = Paint.Style.FILL
        for (shader in arrayOf(baseShader, shineShader, tintShader)) {
            paint.shader = shader
            canvas.drawRoundRect(area, corner, corner, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.35f * density
        paint.shader = rimShader
        canvas.drawRoundRect(area, corner, corner, paint)
        paint.strokeWidth = 0.6f * density
        paint.shader = null
        paint.color = Color.argb(lit(30), 218, 239, 255)
        canvas.drawRoundRect(edge, (corner - density).coerceAtLeast(0f), (corner - density).coerceAtLeast(0f), paint)
        // Restore solid paint defaults before the next draw. This is important because
        // assigning paint.color also changes paint alpha.
        paint.color = Color.WHITE
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) { drawableAlpha = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun getAlpha() = drawableAlpha
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Suppress("DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun getOutline(outline: Outline) {
        if (!bounds.isEmpty) outline.setRoundRect(bounds, corner)
        outline.alpha = 0.85f
    }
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
    private val accent = appearance.accent(appType)
    private val iconDark = Color.parseColor(if (appType == "IG") "#493148" else "#173E39")

    init {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(10), dp(8), dp(10))
        elevation = dp(8).toFloat()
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
            setPadding(dp(10), dp(10), dp(10), dp(10))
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
        addView(avatar, LinearLayout.LayoutParams(dp(42), dp(42)))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, dp(4), 0)
        }
        content.addView(label(appName, 11f, accent, true))
        content.addView(label(sender, 15f, Color.WHITE, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        if (message.isNotBlank()) {
            content.addView(label(message, 13f, Color.parseColor("#E0E8F0"), false).apply {
                maxLines = 2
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
        background = LiquidGlassDrawable(resources.displayMetrics.density, appearance.accent(appType), appearance)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        setShadowLayer(dp(1).toFloat(), 0f, dp(1).toFloat(), Color.argb(145, 0, 0, 0))
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
