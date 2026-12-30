package com.prstn.dynamicbar

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class ClockEditorActivity : Activity() {
    private lateinit var p: SharedPreferences
    private lateinit var renderer: ClockWallpaperRenderer
    private lateinit var preview: View
    private lateinit var photoStatus: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { preview.invalidate(); handler.postDelayed(this, 60000L - System.currentTimeMillis() % 60000L + 100L) }
    }
    private val bg = 0xFF101720.toInt()
    private val textColor = 0xFFF0F6FA.toInt()
    private val muted = 0xFFAEBFCC.toInt()
    private val mint = 0xFF8AE9D3.toInt()
    private var importing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = ClockSettings.prefs(this)
        renderer = ClockWallpaperRenderer(this)
        window.statusBarColor = bg; window.navigationBarColor = bg
        val root = column().apply { setPadding(dp(20), dp(16), dp(20), dp(24)) }
        root.addView(button("‹  Kembali", false) { finish() })
        root.addView(label("Liquid Clock", 28f, true), lp(14))
        root.addView(label("Rancang jam di dalam wallpaper. Terapkan melalui pemilih wallpaper Android.", 14f, false, muted), lp(6))
        preview = object : View(this) {
            override fun onDraw(canvas: Canvas) { super.onDraw(canvas); renderer.draw(canvas, width, height) }
        }.apply { contentDescription = "Pratinjau wallpaper dengan jam kustom" }
        val metrics = resources.displayMetrics
        val ratio = (metrics.heightPixels.toFloat() / metrics.widthPixels.coerceAtLeast(1)).coerceIn(1.6f, 2.5f)
        val previewWidth = minOf(dp(216), (dp(460) / ratio).toInt(), metrics.widthPixels - dp(48)).coerceAtLeast(dp(100))
        val previewHeight = (previewWidth * ratio).toInt()
        root.addView(preview, LinearLayout.LayoutParams(previewWidth, previewHeight).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(14); bottomMargin = dp(15)
        })
        root.addView(button("Terapkan wallpaper jam", true) { applyWallpaper() }, lp(4))
        root.addView(label("Jika itel OS menawarkan layar kunci, pilih Layar kunci. Jam bawaan Android tidak diganti otomatis.", 12f, false, muted), lp(7))

        val assets = panel()
        assets.addView(label("Wallpaper & kedalaman", 18f, true))
        photoStatus = label("", 12f, false, muted)
        assets.addView(photoStatus, lp(6))
        refreshPhotoStatus()
        assets.addView(button("Pilih wallpaper", true) { pick(false) }, lp(9))
        assets.addView(toggle("Smart Depth otomatis", ClockSettings.SMART_DEPTH, true), lp(4))
        assets.addView(button("Deteksi ulang objek", false) { runSmartDepth() }, lp(6))
        assets.addView(label("JPG, PNG, WebP. Model dipakai hanya saat foto dipilih atau deteksi ulang. Unduhan model pertama melalui Google Play services mungkin diperlukan.", 12f, false, muted), lp(5))
        assets.addView(button("Layer manual (opsional)", false) { pick(true) }, lp(6))
        assets.addView(toggle("Objek di depan jam", ClockSettings.DEPTH, true), lp(4))
        assets.addView(label("Jika deteksi otomatis gagal, gunakan layer transparan manual yang memiliki framing sama.", 12f, false, muted), lp(4))
        assets.addView(button("Hapus layer depan", false) { if (!importing) { ClockAssets.remove(this, true); refreshPhotoStatus(); preview.invalidate() } }, lp(7))
        assets.addView(button("Gunakan wallpaper abstrak", false) { if (!importing) { ClockAssets.remove(this, false); refreshPhotoStatus(); preview.invalidate() } }, lp(4))
        assets.addView(slider("Gelapkan foto", ClockSettings.DARKEN, 10, 0, 60, "%"), lp(8))
        root.addView(assets, lp(18))

        val style = panel()
        style.addView(label("Tampilan jam", 18f, true))
        style.addView(choice("Font", ClockSettings.FONT, ClockSettings.fonts, 0), lp(8))
        style.addView(choice("Gaya", ClockSettings.STYLE, ClockSettings.styles, 1), lp(6))
        style.addView(button("Warna jam kustom", false) { chooseColor() }, lp(6))
        val palette = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf(0xFFF0F7FF.toInt(), 0xFF9EEEDF.toInt(), 0xFFB4CDFF.toInt(), 0xFFF1BCCF.toInt(), 0xFFFFD794.toInt(), 0xFF212735.toInt()).forEach { color ->
            val chip = View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(dp(1), 0xBFFFFFFF.toInt()) }
                contentDescription = String.format("Warna #%06X", color and 0xFFFFFF)
                setOnClickListener { p.edit().putInt(ClockSettings.COLOR, color).apply(); preview.invalidate() }
            }
            palette.addView(chip, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(4); rightMargin = dp(4) })
        }
        style.addView(palette, lp(10))
        style.addView(slider("Ukuran jam", ClockSettings.SIZE, 27, 12, 40, "%"), lp(10))
        style.addView(slider("Posisi horizontal", ClockSettings.X, 50, 10, 90, "%"), lp(6))
        style.addView(slider("Posisi vertikal", ClockSettings.Y, 25, 10, 82, "%"), lp(6))
        style.addView(slider("Kepekatan jam", ClockSettings.OPACITY, 96, 25, 100, "%"), lp(6))
        style.addView(toggle("Tampilkan tanggal", ClockSettings.SHOW_DATE, true))
        style.addView(toggle("Format 12 jam", ClockSettings.TWELVE_HOUR, false))
        style.addView(button("Reset gaya jam", false) {
            val e = p.edit()
            listOf(ClockSettings.FONT, ClockSettings.STYLE, ClockSettings.COLOR, ClockSettings.SIZE, ClockSettings.X, ClockSettings.Y,
                ClockSettings.OPACITY, ClockSettings.SHOW_DATE, ClockSettings.TWELVE_HOUR, ClockSettings.DARKEN, ClockSettings.DEPTH).forEach { e.remove(it) }
            e.apply(); recreate()
        }, lp(12))
        root.addView(style, lp(14))
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(root) })
    }
    override fun onResume() { super.onResume(); handler.removeCallbacks(tick); handler.post(tick); refreshPhotoStatus() }
    override fun onPause() { handler.removeCallbacks(tick); renderer.release(); super.onPause() }
    override fun onDestroy() { renderer.release(); super.onDestroy() }

    private fun applyWallpaper() {
        if (importing) return
        try {
            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, ClockWallpaperService::class.java))
            startActivity(intent)
        } catch (_: RuntimeException) {
            try { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
            catch (_: RuntimeException) { Toast.makeText(this, "Pemilih live wallpaper tidak tersedia di perangkat ini.", Toast.LENGTH_LONG).show() }
        }
    }
    @Suppress("DEPRECATION")
    private fun pick(foreground: Boolean) {
        if (importing) return
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), if (foreground) 2202 else 2201)
        } catch (_: RuntimeException) { Toast.makeText(this, "Pemilih foto tidak tersedia.", Toast.LENGTH_SHORT).show() }
    }
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || (requestCode != 2201 && requestCode != 2202)) return
        val uri = data?.data ?: return
        if (importing) return
        importing = true
        photoStatus.text = "Mengimpor foto…"
        val app = applicationContext
        val auto = requestCode == 2201 && p.getBoolean(ClockSettings.SMART_DEPTH,true)
        Thread {
            val success = ClockAssets.importImage(app, uri, requestCode == 2202)
            val detail = if (success && auto) SmartDepth.generate(app)
                else if (success) "Foto diperbarui." else "Gagal membaca foto. Gunakan gambar yang valid."
            runOnUiThread {
                importing = false
                if (!isDestroyed) {
                    refreshPhotoStatus()
                    preview.invalidate()
                    Toast.makeText(this, detail, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
    private fun runSmartDepth() {
        if (importing) return
        importing = true; photoStatus.text = "Mendeteksi objek sekali…"
        val app = applicationContext
        Thread {
            val result = SmartDepth.generate(app)
            runOnUiThread {
                importing = false
                if (!isDestroyed) {
                    refreshPhotoStatus(); preview.invalidate()
                    Toast.makeText(this,result,Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
    private fun refreshPhotoStatus() {
        if (!::photoStatus.isInitialized || importing) return
        photoStatus.text = (if (ClockAssets.file(this, false).exists()) "Foto sendiri" else "Latar abstrak bawaan") +
            (if (ClockAssets.file(this, true).exists()) " • Layer depan tersedia" else " • Belum ada layer depan")
    }
    private fun chooseColor() {
        val entry = EditText(this).apply { setSingleLine(); setText(String.format("#%06X", p.getInt(ClockSettings.COLOR, 0xFFF0F7FF.toInt()) and 0xFFFFFF)) }
        val dialog = AlertDialog.Builder(this).setTitle("Warna jam (HEX)").setView(entry).setNegativeButton("Batal", null).setPositiveButton("Terapkan", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val hex = entry.text.toString().trim().removePrefix("#")
                if (!hex.matches(Regex("[0-9a-fA-F]{6}"))) { entry.error = "Gunakan 6 digit HEX"; return@setOnClickListener }
                p.edit().putInt(ClockSettings.COLOR, (0xFF000000.toInt() or hex.toInt(16))).apply()
                preview.invalidate(); dialog.dismiss()
            }
        }; dialog.show()
    }
    private fun choice(label: String, key: String, choices: List<String>, def: Int): Button {
        val b = button("$label • ${choices[p.getInt(key, def).coerceIn(0, choices.lastIndex)]}", false) {}
        b.setOnClickListener {
            AlertDialog.Builder(this).setTitle(label).setSingleChoiceItems(choices.toTypedArray(), p.getInt(key, def).coerceIn(0, choices.lastIndex)) { dialog, i ->
                p.edit().putInt(key, i).apply(); b.text = "$label • ${choices[i]}"; preview.invalidate(); dialog.dismiss()
            }.setNegativeButton("Batal", null).show()
        }; return b
    }
    private fun slider(name: String, key: String, def: Int, minValue: Int, maxValue: Int, suffix: String) = column().apply {
        val v = p.getInt(key, def).coerceIn(minValue, maxValue)
        val title = label("$name • $v$suffix", 14f, true); addView(title)
        addView(SeekBar(this@ClockEditorActivity).apply {
            max = maxValue - minValue; progress = v - minValue; contentDescription = name
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    title.text = "$name • ${progress + minValue}$suffix"
                    if (fromUser) { p.edit().putInt(key, progress + minValue).apply(); preview.invalidate() }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
    }
    private fun toggle(label: String, key: String, def: Boolean) = Switch(this).apply {
        text = label; setTextColor(textColor); minHeight = dp(44); isChecked = p.getBoolean(key, def)
        setOnCheckedChangeListener { _, checked -> p.edit().putBoolean(key, checked).apply(); preview.invalidate() }
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun panel() = column().apply { background = shape(0xFF1A2934.toInt(), 22); setPadding(dp(15), dp(15), dp(15), dp(15)) }
    private fun label(value: String, size: Float, bold: Boolean, color: Int = textColor) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }
    private fun button(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(if (primary) bg else textColor)
        backgroundTintList = null; stateListAnimator = null; background = shape(if (primary) mint else 0xFF2A3E4C.toInt(), 13)
        minHeight = dp(45); setOnClickListener { action() }
    }
    private fun shape(c: Int, radius: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(radius).toFloat() }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
}
