package com.prstn.dynamicbar

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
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
    private lateinit var previewHost: LinearLayout
    private lateinit var glassPreview: GlassNotificationView
    private var previewType = "WA"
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

        root.addView(text("P65 Liquid Suite", 27f, white, true))
        root.addView(text("Personalisasi kamera depan itel P65.", 14f, muted), lp(6))
        val targets = mutableMapOf<String, View>()
        val nav = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row().apply {
                listOf("Dynamic Bar", "Tema", "Warna", "Notifikasi", "Live Activity", "Widget", "Lock Screen", "Izin").forEach { name ->
                    addView(button(name, false) {
                        targets[name]?.let { target ->
                            val rect = Rect(0, 0, target.width, target.height)
                            root.offsetDescendantRectToMyCoords(target, rect)
                            scroll.smoothScrollTo(0, rect.top)
                        }
                    }, LinearLayout.LayoutParams(-2, dp(44)).apply { rightMargin = dp(6) })
                }
            })
        }
        root.addView(nav, lp(10))
        val hero = card().apply { setPadding(dp(16), dp(17), dp(16), dp(17)) }
        summary = text("", 15f, mint, true)
        hero.addView(summary)
        hero.addView(text("Pratinjau Liquid Glass", 13f, white, true), lp(18))
        val phone = column().apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(53, 118, 128), Color.rgb(40, 51, 83), Color.rgb(95, 51, 93))
            ).apply { cornerRadius = dp(23).toFloat() }
            setPadding(dp(6), dp(12), dp(6), dp(15))
        }
        val notch = View(this).apply { background = shape(Color.BLACK, 10) }
        phone.addView(notch, LinearLayout.LayoutParams(dp(11), dp(11)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        previewHost = column()
        phone.addView(previewHost, lp(10))
        refreshGlassPreview("WA")
        hero.addView(phone, lp(10))
        val tests = row()
        tests.addView(button("Tes WhatsApp", true) { test("WA") }, weight())
        tests.addView(button("Tes Instagram", false) { test("IG") }, weight(8))
        hero.addView(tests, lp(13))
        hero.addView(button("Tes 3 notifikasi sekaligus", false) { DynamicBarOverlay.testQueue(this) }, lp(6))
        val themeChoice = choice("Tema", GlassAppearance.KEY_THEME, GlassThemes.presets.map { it.label }) {
            refreshGlassPreview(previewType); GlassWidgets.refreshAll(this)
        }
        targets["Tema"] = themeChoice
        hero.addView(themeChoice, lp(10))
        val colorChoice = button("Pilih warna aksen kustom", false) { chooseColor() }
        targets["Warna"] = colorChoice
        hero.addView(colorChoice, lp(6))
        hero.addView(button("Gunakan warna bawaan tema", false) {
            prefs.edit().remove(GlassAppearance.KEY_COLOR).apply()
            refreshGlassPreview(previewType); GlassWidgets.refreshAll(this)
        }, lp(4))

        hero.addView(slider("Kepekatan kaca", GlassAppearance.KEY_OPACITY,
            GlassAppearance.DEFAULT_OPACITY, 100, GlassAppearance.MIN_OPACITY, "%") {
                glassPreview.updateAppearance(GlassAppearance.load(prefs))
            }, lp(10))
        hero.addView(slider("Kilau kaca", GlassAppearance.KEY_SHINE,
            GlassAppearance.DEFAULT_SHINE, 100, 0, "%") {
                glassPreview.updateAppearance(GlassAppearance.load(prefs))
            }, lp(4))
        hero.addView(button("Reset efek kaca", false) {
            prefs.edit().remove(GlassAppearance.KEY_OPACITY).remove(GlassAppearance.KEY_SHINE).remove(GlassAppearance.KEY_THEME).remove(GlassAppearance.KEY_COLOR).apply()
            GlassWidgets.refreshAll(this)
            recreate()
        }, lp(8))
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
            "Akses notifikasi", "Memproses notifikasi aplikasi yang kamu pilih secara lokal. Isi dan antrean pesan hanya berada di memori.",
            listenerStatus, "Buka akses notifikasi"
        ) { openListenerSettings() }, lp(10))
        reconnect = button("Sambungkan ulang layanan", false) {
            val ok = PermissionState.reconnect(this)
            Toast.makeText(this, if (ok) "Permintaan koneksi dikirim. Tunggu status layanan." else "Berikan akses notifikasi terlebih dahulu.", Toast.LENGTH_LONG).show()
            updateStatuses()
        }
        targets["Izin"] = overlayStatus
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
        targets["Dynamic Bar"] = style
        style.addView(switch("Aktifkan Dynamic Bar", DynamicBarOverlay.KEY_ENABLED, true) {
            if (!it) DynamicBarOverlay.dismiss()
        })
        style.addView(switch("Sejajarkan ke area kamera", DynamicBarOverlay.KEY_CAMERA, true))
        style.addView(text("P65: pusat layar sebagai cadangan. Android dapat membatasi area kamera/status bar.", 12f, muted))
        style.addView(choice("Animasi masuk", DynamicBarOverlay.KEY_ANIMATION, DynamicBarOverlay.animationLabels) {}, lp(8))
        style.addView(slider("Durasi animasi", DynamicBarOverlay.KEY_ANIMATION_SPEED, 370, 650, 180, " ms"), lp(5))
        style.addView(slider("Jarak dari atas", DynamicBarOverlay.KEY_OFFSET_Y, 8, 96, 0, " dp"), lp(8))
        style.addView(slider("Geser kiri / kanan", DynamicBarOverlay.KEY_OFFSET_X, 0, 60, -60, " dp"), lp(5))
        line(style)
        style.addView(slider("Durasi notifikasi", DynamicBarOverlay.KEY_DURATION, 5, 10, 2, " detik"))
        line(style)
        style.addView(switch("Antrean ikon setelah pop-up", DynamicBarOverlay.KEY_QUEUE, true))
        style.addView(switch("Gestur interaktif", DynamicBarOverlay.KEY_GESTURES, true))
        style.addView(switch("Getaran sentuhan", DynamicBarOverlay.KEY_HAPTIC, true))
        style.addView(text("Tap: antrean • Dua tap: buka aplikasi • Tahan: perluas • Geser kiri/kanan: pilih pesan • Geser atas: tutup.", 12f, muted), lp(5))
        val sourceButton = button("Pilih aplikasi notifikasi (${AppSources.selected(prefs).size})", false) {}
        sourceButton.setOnClickListener { chooseSources(sourceButton) }
        targets["Notifikasi"] = sourceButton
        style.addView(sourceButton, lp(8))
        style.addView(text("Sentuh bar untuk membuka antrean, lalu pilih Balas langsung jika tersedia.", 12f, muted), lp(6))
        style.addView(button("Matikan spanduk bawaan (panduan)", false) {
            AlertDialog.Builder(this).setTitle("Notifikasi tanpa spanduk")
                .setMessage("Pada itel P65: Pengaturan → Aplikasi → pilih aplikasi → Notifikasi → Spanduk OFF. Jangan mematikan Izinkan notifikasi, karena Dynamic Bar memerlukannya.")
                .setPositiveButton("Mengerti", null).show()
        }, lp(6))
        style.addView(switch("Tampilkan isi pesan", DynamicBarOverlay.KEY_MESSAGE, true) { DynamicBarOverlay.dismiss() })
        style.addView(text("Bar otomatis disembunyikan saat layar terkunci.", 12f, muted), lp(5))
        style.addView(button("Reset posisi & durasi", false) {
            prefs.edit().putInt(DynamicBarOverlay.KEY_OFFSET_Y, 8)
                .putInt(DynamicBarOverlay.KEY_DURATION, 5).putInt(DynamicBarOverlay.KEY_OFFSET_X, 0).apply()
            recreate()
        }, lp(12))
        root.addView(style, lp(10))

        section(root, "Live Activity", "Informasi perangkat dan aktivitas singkat di Dynamic Bar.")
        val live = card()
        targets["Live Activity"] = live
        live.addView(switch("Pop-up pengisian & baterai lemah", LiveActivities.KEY_POWER, true))
        live.addView(button("Tes status baterai", false) { LiveActivities.battery(this, manual = true) }, lp(6))
        live.addView(button("Mulai timer", true) {
            val minutes = intArrayOf(1, 3, 5, 10, 15, 30, 60)
            AlertDialog.Builder(this).setTitle("Durasi timer")
                .setItems(minutes.map { "$it menit" }.toTypedArray()) { _, choice ->
                    LiveActivities.startTimer(this, minutes[choice])
                }.setNegativeButton("Batal", null).show()
        }, lp(7))
        live.addView(button("Tampilkan timer aktif", false) { LiveActivities.showTimer(this) }, lp(5))
        live.addView(button("Hentikan timer", false) {
            LiveActivities.stopTimer()
            Toast.makeText(this, "Timer dihentikan.", Toast.LENGTH_SHORT).show()
        }, lp(5))
        live.addView(button("Buka stopwatch", false) { LiveActivities.showStopwatch(this) }, lp(5))
        live.addView(button("Kontrol musik aktif", false) { LiveActivities.showMusic(this) }, lp(5))
        live.addView(text("Timer dan stopwatch berjalan selama proses aplikasi aktif. Kontrol musik mengikuti MediaSession aplikasi pemutar yang sedang aktif.", 12f, muted), lp(8))
        root.addView(live, lp(10))

        section(root, "Widget Liquid Glass", "Tambahkan widget asli ke layar utama itel P65.")
        val widgets = card()
        targets["Widget"] = widgets
        widgets.addView(button("Tambah widget jam digital", true) { pinWidget(ClockGlassWidget::class.java) })
        widgets.addView(button("Tambah widget tanggal", false) { pinWidget(DateGlassWidget::class.java) }, lp(7))
        widgets.addView(button("Tambah widget baterai", false) { pinWidget(BatteryGlassWidget::class.java) }, lp(7))
        widgets.addView(text("Jika tombol pin tidak didukung launcher, tahan layar utama, buka Widget, lalu pilih P65. Widget baterai bisa disentuh untuk refresh.", 12f, muted), lp(9))
        root.addView(widgets, lp(10))

        section(root, "Liquid Clock", "Jam kustom di atas wallpaper layar utama atau layar kunci jika didukung itel OS.")
        val clockCard = card()
        targets["Lock Screen"] = clockCard
        clockCard.addView(text("Clock Wallpaper Studio", 18f, white, true))
        clockCard.addView(text("Pilih foto, font, warna, posisi, ukuran, dan layer objek transparan untuk efek kedalaman.", 13f, muted), lp(7))
        clockCard.addView(button("Buka editor jam wallpaper", true) {
            startActivity(Intent(this, ClockEditorActivity::class.java))
        }, lp(12))
        root.addView(clockCard, lp(10))

        section(root, "Diagnostik", "Gunakan hasil tes untuk membedakan masalah izin dan layanan.")
        val diag = card()
        diagnostic = text("", 13f, muted)
        diag.addView(diagnostic)
        diag.addView(button("Pengaturan baterai perangkat", false) {
            openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appInfo())
        }, lp(12))
        diag.addView(text("Jika layanan sering terputus, periksa pembatasan baterai dan aktivitas latar belakang di Info aplikasi. Opsi ini tidak mengubah izin secara otomatis.", 12f, muted), lp(8))
        root.addView(diag, lp(10))
        root.addView(text("P65 Liquid Suite  •  v2.1 beta", 12f, muted).apply { gravity = Gravity.CENTER }, lp(26))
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

    private fun refreshGlassPreview(type: String) {
        previewType = type
        glassPreview = GlassNotificationView(
            this, type, if (type == "IG") "Instagram" else "WhatsApp",
            if (type == "IG") "Nadia" else "Raka",
            if (type == "IG") "Hai! Aku baru kirim foto." else "Sampai ketemu nanti!",
            GlassAppearance.load(prefs)
        )
        previewHost.removeAllViews()
        previewHost.addView(glassPreview, lp())
    }

    private fun test(type: String) {
        if (type != previewType) refreshGlassPreview(type)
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

    private fun choice(label: String, key: String, options: List<String>, changed: (Int) -> Unit): Button {
        val selected = prefs.getInt(key, 0).coerceIn(0, options.lastIndex)
        val b = button("$label  •  ${options[selected]}", false) {}
        b.setOnClickListener {
            AlertDialog.Builder(this).setTitle(label)
                .setSingleChoiceItems(options.toTypedArray(), prefs.getInt(key, 0).coerceIn(0, options.lastIndex)) { dialog, which ->
                    prefs.edit().putInt(key, which).apply()
                    b.text = "$label  •  ${options[which]}"
                    changed(which); dialog.dismiss()
                }.setNegativeButton("Batal", null).show()
        }
        return b
    }

    private fun chooseColor() {
        val entry = EditText(this).apply {
            hint = "#36D9C5"
            setSingleLine()
            val current = GlassAppearance.load(prefs).customColor
            if (current != null) setText(String.format("#%06X", current and 0xFFFFFF))
        }
        val dialog = AlertDialog.Builder(this).setTitle("Warna aksen (HEX RGB)")
            .setView(entry).setNegativeButton("Batal", null).setPositiveButton("Terapkan", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val hex = entry.text.toString().trim().removePrefix("#")
                if (!hex.matches(Regex("[0-9a-fA-F]{6}"))) { entry.error = "Gunakan 6 digit HEX"; return@setOnClickListener }
                prefs.edit().putInt(GlassAppearance.KEY_COLOR, hex.toInt(16)).apply()
                refreshGlassPreview(previewType); GlassWidgets.refreshAll(this)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun chooseSources(button: Button) {
        val apps = AppSources.catalog(this)
        val selected = AppSources.selected(prefs).toMutableSet()
        val checked = apps.map { it.pkg in selected }.toBooleanArray()
        AlertDialog.Builder(this).setTitle("Aplikasi yang diizinkan")
            .setMultiChoiceItems(apps.map { it.name }.toTypedArray(), checked) { _, index, on ->
                if (on) selected.add(apps[index].pkg) else selected.remove(apps[index].pkg)
            }.setNegativeButton("Batal", null).setPositiveButton("Simpan") { _, _ ->
                prefs.edit().putStringSet(AppSources.KEY_APPS, selected.toSet()).apply()
                button.text = "Pilih aplikasi notifikasi (${selected.size})"
                DynamicBarOverlay.dismiss()
            }.show()
    }

    private fun pinWidget(provider: Class<*>) {
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) {
            try {
                if (manager.requestPinAppWidget(ComponentName(this, provider), null, null)) return
            } catch (_: RuntimeException) { }
        }
        Toast.makeText(this, "Tahan layar utama > Widget > P65 Liquid Suite.", Toast.LENGTH_LONG).show()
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
    private fun slider(label: String, key: String, default: Int, maxValue: Int, minValue: Int, unit: String, changed: (Int) -> Unit = {}): LinearLayout =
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
                        if (fromUser) {
                            prefs.edit().putInt(key, actual).apply()
                            changed(actual)
                        }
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
