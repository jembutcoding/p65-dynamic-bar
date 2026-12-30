package com.prstn.dynamicbar

import android.app.WallpaperManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.util.AtomicFile
import android.view.SurfaceHolder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

object ClockSettings {
    const val PREFS = "p65_clock_wallpaper"
    const val FONT = "clock_font"
    const val STYLE = "clock_style"
    const val COLOR = "clock_color"
    const val X = "clock_x"
    const val Y = "clock_y"
    const val SIZE = "clock_size"
    const val OPACITY = "clock_opacity"
    const val SHOW_DATE = "show_date"
    const val TWELVE_HOUR = "twelve_hour"
    const val DARKEN = "photo_darken"
    const val DEPTH = "depth_enabled"
    const val SMART_DEPTH = "smart_depth_v3"
    const val REVISION = "asset_revision"
    val fonts = listOf("Modern Light", "Bold Rounded", "Condensed", "Elegant Serif", "Monospace", "Classic")
    val styles = listOf("Solid", "Soft Glass", "Outline", "Gradient")
    fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun font(index: Int): Typeface = when (index) {
        0 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        1 -> Typeface.create("sans-serif", Typeface.BOLD)
        2 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
        3 -> Typeface.create("serif", Typeface.NORMAL)
        4 -> Typeface.create("monospace", Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }
}

/** User-selected images are stored only in private app storage, at a bounded resolution. */
object ClockAssets {
    fun file(context: Context, foreground: Boolean) = File(context.filesDir, if (foreground) "clock_foreground.png" else "clock_wallpaper.jpg")
    @Synchronized fun importImage(context: Context, uri: Uri, foreground: Boolean): Boolean {
        var bitmap: Bitmap? = null
        try {
            val longestSide = 1440
            val decoded = if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val w = info.size.width.coerceAtLeast(1)
                    val h = info.size.height.coerceAtLeast(1)
                    val scale = minOf(1f, longestSide.toFloat() / max(w, h))
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > longestSide) sample *= 2
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return false
            }
            bitmap = decoded
            if (foreground && !decoded.hasAlpha()) return false
            val target = AtomicFile(file(context, foreground))
            val stream = target.startWrite()
            try {
                if (!decoded.compress(if (foreground) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 91, stream)) {
                    target.failWrite(stream); return false
                }
                target.finishWrite(stream)
            } catch (_: Exception) {
                target.failWrite(stream); return false
            }
            if (!foreground) AtomicFile(file(context, true)).delete()
            bump(context)
            return true
        } catch (_: Exception) {
            return false
        } catch (_: OutOfMemoryError) {
            return false
        } finally {
            bitmap?.recycle()
        }
    }
    @Synchronized fun remove(context: Context, foreground: Boolean) {
        AtomicFile(file(context, foreground)).delete()
        if (!foreground) AtomicFile(file(context, true)).delete()
        bump(context)
    }
    @Synchronized fun saveSmartLayer(context: Context, bitmap: Bitmap, expectedRevision: Long): Boolean {
        val settings = ClockSettings.prefs(context)
        if (settings.getLong(ClockSettings.REVISION,0L) != expectedRevision || !file(context,false).exists()) return false
        if (!bitmap.hasAlpha()) return false
        val target = AtomicFile(file(context,true))
        return try {
            val stream = target.startWrite()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,stream)) {
                    target.failWrite(stream); false
                } else {
                    target.finishWrite(stream); settings.edit().putBoolean(ClockSettings.DEPTH,true).apply()
                    bump(context); true
                }
            } catch (_: Exception) { target.failWrite(stream); false }
        } catch (_: Exception) { false }
    }

    private fun bump(context: Context) {
        val p = ClockSettings.prefs(context)
        p.edit().putLong(ClockSettings.REVISION, p.getLong(ClockSettings.REVISION, 0L) + 1).apply()
    }
}

/** Same rendering code for the in-app preview and the real live wallpaper. */
class ClockWallpaperRenderer(private val context: Context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val p = ClockSettings.prefs(context)
    private var background: Bitmap? = null
    private var foreground: Bitmap? = null
    private var revision = Long.MIN_VALUE

    private fun decodeBounded(file: File, width: Int, height: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath,bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val desired = maxOf(width,height).coerceAtLeast(320)
        while (maxOf(bounds.outWidth,bounds.outHeight)/(sample*2) >= desired) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply { inSampleSize = sample })
    }
    private fun loadIfNeeded(width: Int, height: Int) {
        val next = p.getLong(ClockSettings.REVISION, 0L)
        if (next == revision) return
        release()
        revision = next
        background = try { decodeBounded(ClockAssets.file(context,false),width,height) } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
        foreground = try { decodeBounded(ClockAssets.file(context,true),width,height) } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
    }

    fun release() {
        background?.recycle()
        foreground?.recycle()
        background = null
        foreground = null
        revision = Long.MIN_VALUE
    }

    private fun centerCrop(c: Canvas, bitmap: Bitmap, w: Float, h: Float) {
        val scale = max(w / bitmap.width, h / bitmap.height)
        val bw = bitmap.width * scale; val bh = bitmap.height * scale
        paint.shader = null; paint.alpha = 255; paint.style = Paint.Style.FILL
        c.drawBitmap(bitmap, null, RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), paint)
    }

    fun draw(c: Canvas, width: Int, height: Int, now: Date = Date()) {
        if (width <= 0 || height <= 0) return
        loadIfNeeded(width,height)
        val w = width.toFloat(); val h = height.toFloat()
        paint.style = Paint.Style.FILL; paint.alpha = 255
        if (background != null) {
            centerCrop(c, background!!, w, h)
        } else {
            // A restrained original abstract wallpaper, not a copied system design.
            paint.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF192C45.toInt(), 0xFF233E51.toInt(), 0xFF151B35.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, paint)
            paint.shader = RadialGradient(w * 0.86f, h * 0.20f, w * 0.82f, intArrayOf(0xAA79B5D6.toInt(), 0x0079B5D6), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, paint)
            paint.shader = RadialGradient(w * 0.12f, h * 0.78f, w * 0.95f, intArrayOf(0xAA7862AC.toInt(), 0x007862AC), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }
        val darken = (p.getInt(ClockSettings.DARKEN, 10).coerceIn(0, 60) * 255 / 100)
        paint.color = Color.argb(darken, 0, 0, 0)
        c.drawRect(0f, 0f, w, h, paint)

        val twelve = p.getBoolean(ClockSettings.TWELVE_HOUR, false)
        val clock = SimpleDateFormat(if (twelve) "h:mm" else "HH:mm", Locale.getDefault()).format(now)
        val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
        val x = w * p.getInt(ClockSettings.X, 50).coerceIn(10, 90) / 100f
        val y = h * p.getInt(ClockSettings.Y, 25).coerceIn(10, 82) / 100f
        val style = p.getInt(ClockSettings.STYLE, 1).coerceIn(0, 3)
        val color = p.getInt(ClockSettings.COLOR, 0xFFF0F7FF.toInt())
        val alpha = p.getInt(ClockSettings.OPACITY, 96).coerceIn(25, 100) * 255 / 100
        val tint = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        paint.typeface = ClockSettings.font(p.getInt(ClockSettings.FONT, 0))
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = w * p.getInt(ClockSettings.SIZE, 27).coerceIn(12, 40) / 100f
        val maxWidth = w * 0.94f
        val measured = paint.measureText(clock)
        if (measured > maxWidth) paint.textSize *= maxWidth / measured
        val clockSize = paint.textSize
        val textWidth = paint.measureText(clock)
        val half = textWidth / 2f + w * 0.018f
        val cx = x.coerceIn(half.coerceAtMost(w / 2), (w - half).coerceAtLeast(w / 2))
        val fm = paint.fontMetrics
        val baseline = y - (fm.ascent + fm.descent) / 2f
        paint.color = tint
        paint.shader = null
        paint.style = Paint.Style.FILL
        if (style == 1) {
            paint.setShadowLayer(w * 0.018f, 0f, w * 0.008f, 0xAA000000.toInt())
            paint.shader = LinearGradient(0f, baseline + fm.ascent, 0f, baseline + fm.descent,
                intArrayOf(tint, Color.argb((alpha * 0.60f).toInt(), Color.red(color), Color.green(color), Color.blue(color))),
                null, Shader.TileMode.CLAMP)
        } else if (style == 2) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = (w * 0.004f).coerceAtLeast(1f)
        } else if (style == 3) {
            paint.shader = LinearGradient(cx - textWidth / 2f, 0f, cx + textWidth / 2f, clockSize,
                intArrayOf(tint, Color.argb(alpha, 160, 210, 255), Color.argb(alpha, 215, 167, 255)), null, Shader.TileMode.CLAMP)
        } else paint.setShadowLayer(w * 0.008f, 0f, w * 0.003f, 0x99000000.toInt())
        c.drawText(clock, cx, baseline, paint)
        paint.clearShadowLayer(); paint.shader = null; paint.style = Paint.Style.FILL
        if (p.getBoolean(ClockSettings.SHOW_DATE, true)) {
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            paint.textSize = w * 0.044f
            paint.color = tint
            val label = if (twelve) "$date  •  ${SimpleDateFormat("a", Locale.getDefault()).format(now)}" else date
            if (paint.measureText(label) > maxWidth) paint.textSize *= maxWidth / paint.measureText(label)
            c.drawText(label, cx, baseline + fm.descent + w * 0.063f, paint)
        }
        // A chosen transparent PNG is the foreground layer and can cover the clock.
        // The PNG is either generated on demand by Smart Depth or chosen manually.
        if (p.getBoolean(ClockSettings.DEPTH, true) && foreground != null) centerCrop(c, foreground!!, w, h)
    }
}

class ClockWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = ClockEngine()
    inner class ClockEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val renderer = ClockWallpaperRenderer(this@ClockWallpaperService)
        private val prefs = ClockSettings.prefs(this@ClockWallpaperService)
        private var surfaceReady = false
        private var active = false
        private var w = 0
        private var h = 0
        private val redraw = Runnable { renderAndSchedule() }
        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            prefs.registerOnSharedPreferenceChangeListener(this)
        }
        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            w = width; h = height; surfaceReady = true
            renderAndSchedule(force = true)
        }
        override fun onVisibilityChanged(visible: Boolean) {
            active = visible
            if (visible) renderAndSchedule() else { handler.removeCallbacks(redraw); renderer.release() }
        }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false; handler.removeCallbacks(redraw); renderer.release(); super.onSurfaceDestroyed(holder)
        }
        override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
            if (active) handler.post(redraw)
        }
        private fun renderAndSchedule(force: Boolean = false) {
            handler.removeCallbacks(redraw)
            if (surfaceReady && (active || force)) {
                val holder = surfaceHolder
                var canvas: Canvas? = null
                try {
                    canvas = holder.lockCanvas()
                    canvas?.let { renderer.draw(it, w, h) }
                } catch (_: RuntimeException) { }
                finally { canvas?.let { try { holder.unlockCanvasAndPost(it) } catch (_: RuntimeException) { } } }
            }
            if (active && surfaceReady) {
                // Minute-level updates only while visible: no wake locks or foreground service.
                val delay = 60000L - (System.currentTimeMillis() % 60000L) + 80L
                handler.postDelayed(redraw, delay)
            }
        }
        override fun onDestroy() {
            handler.removeCallbacks(redraw)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            renderer.release()
            super.onDestroy()
        }
    }
}
