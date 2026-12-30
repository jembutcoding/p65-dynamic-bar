package com.prstn.dynamicbar

import android.app.WallpaperManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import kotlin.math.roundToInt

enum class GlassQuality(val label: String) {
    LITE("Lite"), BALANCED("Balanced"), ULTRA("Ultra");
    companion object {
        fun from(value: Int) = values()[value.coerceIn(0, values().lastIndex)]
    }
}

/** Uses the OS wallpaper color palette only. Never reads wallpaper pixels or screen content. */
internal object WallpaperAccent {
    private var lastAt = -15000L
    private var lastColor: Int? = null
    fun invalidate() { lastAt = -15000L }
    fun read(context: Context?): Int? {
        if (context == null || Build.VERSION.SDK_INT < 27) return null
        val now = SystemClock.elapsedRealtime()
        if (now - lastAt < 15000L) return lastColor
        lastAt = now
        lastColor = try {
            WallpaperManager.getInstance(context)
                .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
        } catch (_: RuntimeException) { null }
        return lastColor
    }
}

data class GlassAppearance(
    val opacity: Int,
    val shine: Int,
    val theme: Int = 1,
    val customColor: Int? = null,
    val quality: GlassQuality = GlassQuality.BALANCED,
    val wallpaperColor: Int? = null
) {
    val preset: GlassPreset get() = GlassThemes.presets[theme.coerceIn(0, GlassThemes.presets.lastIndex)]
    fun accent(appType: String): Int {
        val color = customColor ?: wallpaperColor ?: if (theme == 0) when(appType) {
            "IG" -> 0xFFB8E2
            "WA" -> 0x8BF5D7
            "TG" -> 0x90D8FF
            else -> 0xC7E5FF
        } else preset.accent
        // A light accent remains readable on the dark glass base.
        return mixRgb(color, Color.WHITE, 0.35f)
    }
    companion object {
        const val KEY_OPACITY = "glass_opacity"
        const val KEY_SHINE = "glass_shine"
        const val KEY_THEME = "glass_theme"
        const val KEY_COLOR = "glass_custom_color"
        const val KEY_QUALITY = "glass_quality_v3"
        const val KEY_WALLPAPER = "glass_wallpaper_color_v3"
        const val DEFAULT_THEME = 1
        const val DEFAULT_OPACITY = 78
        const val DEFAULT_SHINE = 64
        const val MIN_OPACITY = 70

        fun load(prefs: SharedPreferences, context: Context? = null) = GlassAppearance(
            prefs.getInt(KEY_OPACITY, DEFAULT_OPACITY).coerceIn(MIN_OPACITY, 100),
            prefs.getInt(KEY_SHINE, DEFAULT_SHINE).coerceIn(0, 100),
            prefs.getInt(KEY_THEME, DEFAULT_THEME).coerceIn(0, GlassThemes.presets.lastIndex),
            if (prefs.contains(KEY_COLOR)) prefs.getInt(KEY_COLOR, 0) else null,
            if (Performance.eco(prefs, context)) GlassQuality.LITE else GlassQuality.from(prefs.getInt(KEY_QUALITY, GlassQuality.BALANCED.ordinal)),
            if (prefs.getBoolean(KEY_WALLPAPER, false)) WallpaperAccent.read(context) else null
        )
    }
}

internal fun mixRgb(from: Int, to: Int, amount: Float): Int {
    val t = amount.coerceIn(0f, 1f)
    return Color.rgb(
        (Color.red(from) * (1f-t) + Color.red(to)*t).roundToInt(),
        (Color.green(from) * (1f-t) + Color.green(to)*t).roundToInt(),
        (Color.blue(from) * (1f-t) + Color.blue(to)*t).roundToInt()
    )
}
internal fun alphaColor(color: Int, alpha: Int) =
    Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

/**
 * Shared material for app cards, preview and WindowManager overlay.
 * Refraction is simulated by curved inner rim and directional highlights; pixels
 * behind the overlay are never sampled. No per-frame allocations or bitmap blur.
 * Quality scales shader layers; dimensions are cached when bounds change.
 */
class LiquidGlassDrawable(
    private val density: Float,
    private val accent: Int,
    private val appearance: GlassAppearance,
    private val radiusDp: Float = 28f,
    private val panel: Boolean = false
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()
    private val rim = RectF()
    private val inner = RectF()
    private val reflectionPath = Path()
    private var corner = 0f
    private var base: Shader? = null
    private var reflection: Shader? = null
    private var accentGlow: Shader? = null
    private var specular: Shader? = null
    private var innerRim: Shader? = null
    private var caustic: Shader? = null
    private var drawableAlpha = 255

    private fun lit(n: Int) = (n * appearance.shine.coerceIn(0,100) / 100f).roundToInt()
    private fun tint(n: Int) = alphaColor(accent, n)

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        area.set(bounds)
        area.inset(0.65f * density, 0.65f * density)
        if (area.width() <= 3f*density || area.height() <= 3f*density) {
            area.setEmpty()
            return
        }
        corner = minOf(radiusDp * density, area.width()/2f, area.height()/2f)
        rim.set(area); rim.inset(1.35f*density, 1.35f*density)
        inner.set(area); inner.inset(2.6f*density, 2.6f*density)
        val quality = appearance.quality
        val a = if (panel) 225 else (appearance.opacity * 2.55f).roundToInt()
        val p = appearance.preset
        val tintAmount = if (appearance.wallpaperColor != null || appearance.customColor != null) 0.23f else 0.07f
        val m = if (quality == GlassQuality.LITE) 0f else tintAmount
        base = LinearGradient(area.left, area.top, area.right, area.bottom,
            intArrayOf(
                alphaColor(mixRgb(p.top, accent, m), a),
                alphaColor(mixRgb(p.middle, accent, m*0.6f), a),
                alphaColor(p.bottom, (a + 7).coerceAtMost(255))
            ), floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
        reflection = if (quality == GlassQuality.LITE) null else RadialGradient(
            area.left + area.width()*.16f, area.top - area.height()*.12f,
            maxOf(area.width()*.76f, 1f),
            intArrayOf(alphaColor(0xE6FAFF, lit(65)), alphaColor(0xD9F2FF, lit(18)), 0x00D9F2FF),
            floatArrayOf(0f, .36f, 1f), Shader.TileMode.CLAMP)
        accentGlow = if (quality == GlassQuality.LITE) null else RadialGradient(
            area.right - area.width()*.04f, area.bottom + area.height()*.08f,
            maxOf(area.width()*.65f, 1f),
            intArrayOf(tint(lit(70)), tint(lit(18)), tint(0)),
            floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
        specular = LinearGradient(area.left, area.top, area.right, area.bottom,
            intArrayOf(alphaColor(0xEEFCFF, 35+lit(180)), alphaColor(0xD9F7FF, 20+lit(55)),
                tint(24+lit(85)), alphaColor(0xF0FBFF, 30+lit(125))),
            floatArrayOf(0f,.26f,.66f,1f), Shader.TileMode.CLAMP)
        innerRim = if (quality == GlassQuality.LITE) null else LinearGradient(
            area.left, area.top, area.right, area.bottom,
            intArrayOf(tint(lit(30)), alphaColor(0x070F20, 95), alphaColor(0xE9FCFF, lit(110))),
            floatArrayOf(0f,.50f,1f), Shader.TileMode.CLAMP)
        caustic = if (quality != GlassQuality.ULTRA) null else LinearGradient(
            area.left, area.top, area.right, area.bottom,
            intArrayOf(alphaColor(Color.WHITE, 0), alphaColor(Color.WHITE, lit(112)), tint(lit(96)), tint(0)),
            floatArrayOf(0f,.19f,.67f,1f), Shader.TileMode.CLAMP)
        // Curved specular line along just the upper inner glass edge.
        reflectionPath.reset()
        reflectionPath.moveTo(inner.left + corner*.18f, inner.top + corner*.68f)
        reflectionPath.quadTo(inner.left + corner*.55f, inner.top, inner.left + corner, inner.top)
        reflectionPath.lineTo(inner.right - corner*.88f, inner.top)
        reflectionPath.quadTo(inner.right - corner*.23f, inner.top, inner.right, inner.top + corner*.86f)
    }

    private fun fill(canvas: Canvas, shader: Shader?) {
        if (shader == null) return
        paint.shader = shader
        canvas.drawRoundRect(area, corner, corner, paint)
    }

    override fun draw(canvas: Canvas) {
        if (area.isEmpty || base == null) return
        val saved = if (drawableAlpha == 255) canvas.save() else canvas.saveLayerAlpha(area, drawableAlpha)
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        fill(canvas, base)
        fill(canvas, reflection)
        fill(canvas, accentGlow)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.05f*density
        paint.shader = specular
        canvas.drawRoundRect(area, corner, corner, paint)
        innerRim?.let {
            if (rim.width() > 0f && rim.height() > 0f) {
                paint.shader = it
                paint.strokeWidth = .9f*density
                canvas.drawRoundRect(rim, (corner-1.35f*density).coerceAtLeast(0f), (corner-1.35f*density).coerceAtLeast(0f), paint)
            }
        }
        caustic?.let {
            if (inner.width() > 0f && inner.height() > 0f) {
                paint.shader = it
                paint.strokeWidth = 1.25f*density
                paint.strokeCap = Paint.Cap.ROUND
                canvas.drawPath(reflectionPath, paint)
            }
        }
        paint.shader = null
        paint.color = Color.WHITE
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) { drawableAlpha = alpha.coerceIn(0,255); invalidateSelf() }
    override fun getAlpha() = drawableAlpha
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Suppress("DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun getOutline(outline: Outline) {
        if (!bounds.isEmpty) outline.setRoundRect(bounds, corner)
        outline.alpha = .7f
    }
}

/** Original abstract backdrop, rendered once per frame without bitmap allocation. */
internal class LiquidBackdrop(private val accent: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var base: Shader? = null
    private var upper: Shader? = null
    private var lower: Shader? = null
    private val wave = Path()
    private var waveShader: Shader? = null
    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        base = LinearGradient(0f,0f,w,h,intArrayOf(0xFF0D253B.toInt(),0xFF152A42.toInt(),0xFF10192D.toInt()),null,Shader.TileMode.CLAMP)
        upper = RadialGradient(w*.10f,h*.13f,maxOf(w*.95f,1f),intArrayOf(alphaColor(accent,88),alphaColor(accent,0)),null,Shader.TileMode.CLAMP)
        lower = RadialGradient(w*.92f,h*.72f,maxOf(w*1.2f,1f),intArrayOf(0x70856ACF,0x00856ACF),null,Shader.TileMode.CLAMP)
        wave.reset(); wave.moveTo(-w*.1f,h*.36f)
        wave.cubicTo(w*.28f,h*.03f,w*.53f,h*.62f,w*1.1f,h*.23f)
        wave.lineTo(w*1.1f,h*.52f)
        wave.cubicTo(w*.50f,h*.82f,w*.10f,h*.24f,-w*.1f,h*.66f)
        wave.close()
        waveShader = LinearGradient(0f,h*.25f,w,h*.65f,intArrayOf(0x0054CCFA,0x3054CCFA,0x407E83ED,0x007E83ED),null,Shader.TileMode.CLAMP)
    }
    override fun draw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        base?.let { paint.shader = it; canvas.drawRect(bounds, paint) }
        upper?.let { paint.shader = it; canvas.drawRect(bounds, paint) }
        lower?.let { paint.shader = it; canvas.drawRect(bounds, paint) }
        paint.shader = waveShader; canvas.drawPath(wave,paint); paint.shader = null
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Suppress("DEPRECATION") override fun getOpacity() = PixelFormat.OPAQUE
}
