package com.prstn.dynamicbar

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val bg = Color.rgb(11, 16, 22)
    private val surface = Color.rgb(22, 31, 41)
    private val outline = Color.rgb(45, 60, 72)
    private val white = Color.rgb(240, 246, 248)
    private val muted = Color.rgb(160, 177, 188)
    private val mint = Color.rgb(104, 223, 197)
    private val amber = Color.rgb(255, 194, 111)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var overlayStatus: TextView
    private lateinit var listenerStatus: TextView
    private lateinit var summary: TextView
    private lateinit var diagnostic: TextView
    private lateinit var reconnect: Button
    private val refresh = object : Runnable {
        override fun run() {
            updateStatuses()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            clipToPadding = false
        }
        val root = column().apply { setPadding(dp(20), dp(24), dp(20), dp(30)) }

        root.addView(text("P65 Dynamic Bar", 27f, white, true))
        root.addView(text("Notifikasi singkat, tepat di bagian atas layar.", 14f, muted), lp(6))
        val hero = card().apply { setPadding(dp(16), dp(17), dp(16), dp(17)) }
        summary = text("", 15f, mint, true)
        hero.addView(summary)
        hero.addView(text("Pratinjau dynamic bar", 12f, muted, true), lp(18))
        val phone = column().apply {
            background = shape(Color.rgb(11, 20, 27), 22, outline)
            setPadding(dp(9), dp(10), dp(9), dp(10))
        }
        val notch = View(this).apply { background = shape(Color.BLACK, 10) }
        phone.addView(notch, LinearLayout.LayoutParams(dp(12), dp(12)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val preview = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = shape(Color.rgb(5, 9, 13), 22, Color.rgb(45, 66, 74))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val avatar = text("WA", 12f, Color.rgb(7, 31, 29), true).apply {
            gravity = Gravity.CENTER
            background = shape(mint, 14)
        }
        preview.addView(avatar, LinearLayout.LayoutParams(dp(38), dp(38)))
        val body = column().apply { setPadding(dp(11), 0, 0, 0) }
        body.addView(text("WhatsApp", 11f, mint, true))
        body.addView(text("Pesan baru", 15f, white, true), lp(2))
        body.addView(text("Halo! Terima kasih sudah mencoba.", 12f, muted).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, lp(2))
        preview.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
        phone.addView(preview, lp(9))
        hero.addView(phone, lp(10))
        val tests = row()
        tests.addView(button("Tes WhatsApp", true) { test("WA") }, weight())
        tests.addView(button("Tes Instagram", false) { test("IG") }, weight(8))
        hero.addView(tests, lp(13))
        root.addView(hero, lp(22))

        section(root, "Izin & koneksi", "Dua izin diperlukan untuk menampilkan notifikasi dari aplikasi lain.")
        overlayStatus = text("", 13f, amber, true)
        root.addView(permissionCard(
            "Tampil di atas aplikasi", "Menampilkan kartu notifikasi di luar aplikasi. Pada Android 11+, pilih P65 Dynamic Bar dari daftar izin.",
            overlayStatus, "Buka pengaturan overlay"
        ) {
            val action = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                else Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            openSettings(action, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), appInfo())
        }, lp(10))

        listenerStatus = text("", 13f, amber, true)
        root.addView(permissionCard(
            "Akses notifikasi", "Memproses notifikasi WhatsApp dan Instagram secara lokal. Tidak menyimpan isi pesan.",
            listenerStatus, "Buka akses notifikasi"
        ) { openListenerSettings() }, lp(10))
        reconnect = button("Sambungkan ulang layanan", false) {
            val ok = PermissionState.reconnect(this)
            Toast.makeText(this, if (ok) "Permintaan koneksi dikirim. Tunggu status layanan." else "Berikan akses notifikasi terlebih dahulu.", Toast.LENGTH_LONG).show()
            updateStatuses()
        }
        root.addView(reconnect, lp(10))
        root.addView(button("Tampilkan daftar akses notifikasi", false) {
            openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), appInfo())
        }, lp(6))

        if (Build.VERSION.SDK_INT >= 33) {
            val help = card()
            help.addView(text("Jika opsi akses dinonaktifkan", 15f, white, true))
            help.addView(text("Android dapat membatasi akses aplikasi yang dipasang dari APK. Buka Info aplikasi dan baca pesan keamanan Android. Berikan izin hanya jika Anda mempercayai sumber aplikasi.", 13f, muted), lp(7))
            help.addView(button("Buka info aplikasi", false) { openSettings(appInfo(), Intent(Settings.ACTION_SETTINGS)) }, lp(10))
            root.addView(help, lp(10))
        }

        section(root, "Personalisasi", "Atur posisi, waktu tampil, dan aplikasi yang memicu bar.")
        val style = card()
        style.addView(switch("Aktifkan Dynamic Bar", DynamicBarOverlay.KEY_ENABLED, true) {
            if (!it) DynamicBarOverlay.dismiss()
        })
        style.addView(slider("Jarak dari atas", DynamicBarOverlay.KEY_OFFSET_Y, 8, 96, 0, " dp"), lp(8))
        line(style)
        style.addView(slider("Durasi notifikasi", DynamicBarOverlay.KEY_DURATION, 5, 10, 2, " detik"))
        line(style)
        style.addView(switch("WhatsApp / Business", DynamicBarOverlay.KEY_WA, true))
        style.addView(switch("Instagram", DynamicBarOverlay.KEY_IG, true))
        style.addView(switch("Tampilkan isi pesan", DynamicBarOverlay.KEY_MESSAGE, true))
        style.addView(text("Bar otomatis disembunyikan saat layar terkunci.", 12f, muted), lp(5))
        style.addView(button("Reset posisi & durasi", false) {
            prefs.edit().putInt(DynamicBarOverlay.KEY_OFFSET_Y, 8)
                .putInt(DynamicBarOverlay.KEY_DURATION, 5).apply()
            recreate()
        }, lp(12))
        root.addView(style, lp(10))

        section(root, "Diagnostik", "Gunakan hasil tes untuk membedakan masalah izin dan layanan.")
        val diag = card()
        diagnostic = text("", 13f, muted)
        diag.addView(diagnostic)
        diag.addView(button("Pengaturan baterai perangkat", false) {
            openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appInfo())
        }, lp(12))
        diag.addView(text("Jika layanan sering terputus, periksa pembatasan baterai dan aktivitas latar belakang di Info aplikasi. Opsi ini tidak mengubah izin secara otomatis.", 12f, muted), lp(8))
        root.addView(diag, lp(10))
        root.addView(text("P65 Dynamic Bar  •  v1.1", 12f, muted).apply { gravity = Gravity.CENTER }, lp(26))
        scroll.addView(root)
        setContentView(scroll)
        updateStatuses()
    }

    override fun onResume() {
        super.onResume()
        if (PermissionState.listenerGranted(this) && !BarState.connected) PermissionState.reconnect(this)
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    private fun updateStatuses() {
        if (!::summary.isInitialized || !::diagnostic.isInitialized) return
        val overlay = Settings.canDrawOverlays(this)
        val granted = PermissionState.listenerGranted(this)
        val connected = granted && BarState.connected
        overlayStatus.text = if (overlay) "✓  Izin diberikan" else "○  Belum diberikan"
        overlayStatus.setTextColor(if (overlay) mint else amber)
        listenerStatus.text = when {
            connected -> "✓  Izin diberikan • Layanan terhubung"
            granted -> "◷  Izin diberikan • Menunggu koneksi"
            else -> "○  Belum diberikan"
        }
        listenerStatus.setTextColor(if (connected) mint else amber)
        val enabled = prefs.getBoolean(DynamicBarOverlay.KEY_ENABLED, true)
        summary.text = when {
            !enabled -> "Dynamic Bar dijeda"
            overlay && connected -> "●  Dynamic Bar siap digunakan"
            overlay && granted -> "◷  Izin lengkap • Menunggu layanan"
            else -> "◷  Perlu penyiapan • ${listOf(overlay, granted).count { it }}/2 izin"
        }
        summary.setTextColor(if (enabled && overlay && connected) mint else amber)
        reconnect.isEnabled = granted && !connected
        reconnect.alpha = if (reconnect.isEnabled) 1f else 0.45f
        diagnostic.text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nOverlay: ${if (overlay) "Diizinkan" else "Tidak diizinkan"}\nListener: ${if (connected) "Terhubung" else "Belum terhubung"}\nHasil overlay: ${BarState.lastOverlay}"
    }

    private fun test(type: String) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Aktifkan izin tampil di atas aplikasi.", Toast.LENGTH_LONG).show()
            return
        }
        DynamicBarOverlay.show(this, type, if (type == "WA") "WhatsApp" else "Instagram",
            "P65 Dynamic Bar", "Pratinjau notifikasi berhasil dipanggil.", isPreview = true) { result ->
            Toast.makeText(this, result, Toast.LENGTH_LONG).show()
            updateStatuses()
        }
    }

    private fun openListenerSettings() {
        val general = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        if (Build.VERSION.SDK_INT >= 30) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, PermissionState.component(this).flattenToString())
            openSettings(detail, general, appInfo())
        } else openSettings(general, appInfo())
    }

    private fun appInfo() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

    private fun openSettings(vararg intents: Intent) {
        for (intent in intents) {
            try { startActivity(intent); return }
            catch (_: ActivityNotFoundException) { }
            catch (_: SecurityException) { }
        }
        Toast.makeText(this, "Buka pengaturan Android dan cari P65 Dynamic Bar secara manual.", Toast.LENGTH_LONG).show()
    }

    private fun permissionCard(title: String, desc: String, status: TextView, action: String, onClick: () -> Unit): LinearLayout =
        card().apply {
            addView(text(title, 17f, white, true))
            addView(status, lp(7))
            addView(text(desc, 13f, muted), lp(7))
            addView(button(action, true, onClick), lp(12))
        }

    private fun section(root: LinearLayout, title: String, desc: String) {
        root.addView(text(title, 21f, white, true), lp(26))
        root.addView(text(desc, 13f, muted), lp(4))
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun card() = column().apply {
        background = shape(surface, 22, outline)
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private fun button(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 13f
        isAllCaps = false
        setTextColor(if (primary) Color.rgb(8, 31, 30) else white)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        minHeight = dp(48)
        minimumHeight = dp(48)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        backgroundTintList = null
        stateListAnimator = null
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(30, 255, 255, 255)),
            shape(if (primary) mint else Color.rgb(32, 45, 57), 14, if (primary) null else outline), null)
        setOnClickListener { action() }
    }
    private fun switch(label: String, key: String, default: Boolean, changed: (Boolean) -> Unit = {}) =
        Switch(this).apply {
            text = label
            textSize = 15f
            setTextColor(white)
            minHeight = dp(49)
            isChecked = prefs.getBoolean(key, default)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).apply()
                changed(checked)
                updateStatuses()
            }
        }
    private fun slider(label: String, key: String, default: Int, maxValue: Int, minValue: Int, unit: String): LinearLayout =
        column().apply {
            val initial = prefs.getInt(key, default).coerceIn(minValue, maxValue)
            val labelView = text("$label  •  $initial$unit", 14f, white, true)
            addView(labelView, lp(6))
            addView(SeekBar(this@MainActivity).apply {
                max = maxValue - minValue
                progress = initial - minValue
                contentDescription = label
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        val actual = value + minValue
                        labelView.text = "$label  •  $actual$unit"
                        if (fromUser) prefs.edit().putInt(key, actual).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }, lp(4))
        }
    private fun line(root: LinearLayout) {
        root.addView(View(this).apply { setBackgroundColor(outline) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(8); bottomMargin = dp(8) })
    }
    private fun shape(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun weight(left: Int = 0) = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(left) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
