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
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val bg = Color.rgb(11, 16, 22)
    private val outline = Color.rgb(45, 60, 72)
    private val white = Color.rgb(240, 246, 248)
    private val muted = Color.rgb(160, 177, 188)
    private val mint = Color.rgb(104, 223, 197)
    private val amber = Color.rgb(255, 194, 111)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private var overlayStatus: TextView? = null
    private var listenerStatus: TextView? = null
    private var summary: TextView? = null
    private var diagnostic: TextView? = null
    private var reconnect: Button? = null
    private val previewHosts = mutableListOf<LinearLayout>()
    private val glassPreviews = mutableListOf<GlassNotificationView>()
    private val glassCards = mutableListOf<LinearLayout>()
    private val previewBackdrops = mutableListOf<LinearLayout>()
    private var batteryPreview: TextView? = null
    private val pageViews = mutableListOf<ScrollView>()
    private val pageRoots = mutableListOf<LinearLayout>()
    private var builtPage = -1
    private var resumed = false
    private val navItems = mutableListOf<LinearLayout>()
    private lateinit var shell: LinearLayout
    private lateinit var nav: LinearLayout
    private var currentPage = 0
    private var pendingMaterial = Runnable { refreshMaterials() }
    private var widgetRefreshPending = false
    private val pendingWidgetRefresh = Runnable { widgetRefreshPending = false; GlassWidgets.refreshAll(this) }
    private var previewType = "WA"
    private val refresh = object : Runnable {
        override fun run() {
            updateStatuses()
            handler.postDelayed(this, if(Performance.eco(prefs,this@MainActivity)) 5000L else 2500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val frame = FrameLayout(this)
        shell = column().apply { background = LiquidBackdrop(appearance().accent("UI")) }
        val pageLayer = FrameLayout(this)
        shell.addView(pageLayer, LinearLayout.LayoutParams(-1, 0, 1f))
        nav = row().apply {
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = material(25f)
        }
        shell.addView(nav, LinearLayout.LayoutParams(-1, dp(66)).apply {
            setMargins(dp(12),dp(4),dp(12),dp(10))
        })
        frame.addView(shell, FrameLayout.LayoutParams(-1, -1))

        page(pageLayer, "Liquid Suite", "Personalisasi itel P65")
        page(pageLayer, "Dynamic Bar", "Notifikasi interaktif di sekitar kamera")
        page(pageLayer, "Widget", "Material kaca untuk layar utama")
        page(pageLayer, "Theme Studio", "Atur material kaca dan warna")
        page(pageLayer, "Lainnya", "Performa, pembaruan, aktivitas dan izin")

        val labels = listOf("Beranda", "Bar", "Widget", "Tema", "Lainnya")
        labels.forEachIndexed { i, name ->
            val tab = column().apply {
                gravity = Gravity.CENTER
                addView(SuiteNavIcon(this@MainActivity, i), LinearLayout.LayoutParams(dp(23),dp(23)))
                addView(text(name, 11f, muted, true).apply { gravity = Gravity.CENTER; maxLines = 1 }, lp(3))
                contentDescription = name
                isFocusable = true
                setOnClickListener { selectPage(i) }
            }
            navItems.add(tab)
            nav.addView(tab, LinearLayout.LayoutParams(0,-1,1f))
        }
        setContentView(frame)
        selectPage(savedInstanceState?.getInt("page") ?: 0)
        updateStatuses()
    }

    private fun buildHome(home: LinearLayout) {
        // Dashboard stays short: essentials, shared overlay preview and shortcuts.
        val status = card()
        summary = text("", 15f, mint, true)
        status.addView(requireNotNull(summary))
        status.addView(text("Versi ${Updater.versionName(this)}", 12f, muted), lp(6))
        status.addView(button("Periksa izin & koneksi", false) { selectPage(4) }, lp(10))
        home.addView(status, lp(18))
        val updaterCard = card()
        updaterCard.addView(text("Pusat pembaruan", 16f, white, true))
        updaterCard.addView(button("Cek update",false) { startActivity(Intent(this,UpdaterActivity::class.java)) },lp(8))
        home.addView(updaterCard,lp(10))
        val hero = card()
        hero.addView(text("Pratinjau Dynamic Bar", 16f, white, true))
        addPreview(hero)
        hero.addView(button("Kustomisasi Dynamic Bar", true) { selectPage(1) }, lp(12))
        home.addView(hero, lp(12))
        section(home, "Personalisasi", "Pilih fitur yang ingin diatur.")
        val quick = row()
        quick.addView(quickTile("Bar", "Posisi & gestur", 1), weight())
        quick.addView(quickTile("Widget", "Layar utama", 2), weight(8))
        quick.addView(quickTile("Tema", "Material", 3), weight(8))
        home.addView(quick, lp(8))
        val activityCard = card()
        activityCard.addView(text("Live Activity", 18f, white, true))
        activityCard.addView(text("Baterai, timer, stopwatch dan musik.", 13f, muted), lp(4))
        activityCard.addView(button("Buka Live Activity", false) {
            selectPage(4)
            pageRoots[4].post {
                val target = liveAnchor
                if (target != null) pageViews[4].smoothScrollTo(0, target.top)
            }
        }, lp(10))
        home.addView(activityCard, lp(10))

    }

    private fun buildBar(bar: LinearLayout) {
        val barPreview = card()
        barPreview.addView(text("Pratinjau & pengujian", 16f, white, true))
        addPreview(barPreview)
        val tests = row()
        tests.addView(button("Tes WA", true) { test("WA") }, weight())
        tests.addView(button("Tes IG", false) { test("IG") }, weight(8))
        barPreview.addView(tests, lp(12))
        barPreview.addView(button("Tes 3 notifikasi", false) { DynamicBarOverlay.testQueue(this) }, lp(5))
        bar.addView(barPreview, lp(16))
        section(bar, "Personalisasi", "Atur posisi, waktu tampil, dan aplikasi yang memicu bar.")
        val style = card()
        style.addView(switch("Aktifkan Dynamic Bar", DynamicBarOverlay.KEY_ENABLED, true) {
            if (!it) DynamicBarOverlay.dismiss()
        })
        style.addView(switch("Sejajarkan ke area kamera", DynamicBarOverlay.KEY_CAMERA, true))
        style.addView(text("P65: pusat layar sebagai cadangan. Android dapat membatasi area kamera/status bar.", 12f, muted))
        style.addView(choice("Animasi masuk", DynamicBarOverlay.KEY_ANIMATION, DynamicBarOverlay.animationLabels) {}, lp(8))
        style.addView(switch("Animasi spring", DynamicBarOverlay.KEY_SPRING, true))
        style.addView(slider("Durasi animasi", DynamicBarOverlay.KEY_ANIMATION_SPEED, 370, 650, 180, " ms"), lp(5))
        style.addView(slider("Jarak dari atas", DynamicBarOverlay.KEY_OFFSET_Y, 8, 96, 0, " dp"), lp(8))
        style.addView(slider("Geser kiri / kanan", DynamicBarOverlay.KEY_OFFSET_X, 0, 60, -60, " dp"), lp(5))
        line(style)
        style.addView(text("Size Editor",18f,white,true))
        style.addView(slider("Lebar bar",Performance.KEY_WIDTH,Performance.DEFAULT_WIDTH,96,55,"%") { refreshGlassPreview(previewType) },lp(6))
        style.addView(slider("Tinggi minimum",Performance.KEY_HEIGHT,Performance.DEFAULT_HEIGHT,110,48," dp") { refreshGlassPreview(previewType) },lp(4))
        style.addView(slider("Kelengkungan",Performance.KEY_RADIUS,Performance.DEFAULT_RADIUS,40,8," dp") { refreshGlassPreview(previewType) },lp(4))
        style.addView(slider("Ukuran ikon",Performance.KEY_ICON,Performance.DEFAULT_ICON,48,24," dp") { refreshGlassPreview(previewType) },lp(4))
        style.addView(slider("Ukuran teks",Performance.KEY_TEXT,Performance.DEFAULT_TEXT,120,85,"%") { refreshGlassPreview(previewType) },lp(4))
        style.addView(text("Tinggi dapat bertambah mengikuti teks. Lebar panel antrean dibatasi agar tetap terbaca.",12f,muted),lp(4))
        style.addView(button("Reset ukuran",false) {
            prefs.edit().remove(Performance.KEY_WIDTH).remove(Performance.KEY_HEIGHT).remove(Performance.KEY_RADIUS)
                .remove(Performance.KEY_ICON).remove(Performance.KEY_TEXT).apply()
            recreate()
        },lp(8))
        line(style)
        style.addView(slider("Durasi notifikasi", DynamicBarOverlay.KEY_DURATION, 5, 10, 2, " detik"))
        line(style)
        style.addView(switch("Antrean ikon setelah pop-up", DynamicBarOverlay.KEY_QUEUE, true))
        style.addView(switch("Gestur interaktif", DynamicBarOverlay.KEY_GESTURES, true))
        style.addView(switch("Getaran sentuhan", DynamicBarOverlay.KEY_HAPTIC, true))
        style.addView(choice("Dua tap",NotificationOptions.KEY_DOUBLE_TAP,NotificationOptions.actions,0){},lp(6))
        style.addView(choice("Tahan",NotificationOptions.KEY_LONG_PRESS,NotificationOptions.actions,2){},lp(5))
        style.addView(text("Tap: antrean • Geser kiri/kanan: pilih pesan • Geser atas: tutup.",12f,muted),lp(5))
        val sourceButton = button("Pilih aplikasi notifikasi (${AppSources.selected(prefs).size})", false) {}
        sourceButton.setOnClickListener { chooseSources(sourceButton) }
        style.addView(sourceButton, lp(8))
        style.addView(button("Atur aplikasi prioritas",false) { choosePriority() },lp(5))
        style.addView(switch("Foto kontak jika tersedia",NotificationOptions.KEY_AVATAR,false))
        style.addView(text("Foto kontak tidak dipakai saat Eco aktif.",12f,muted))
        style.addView(switch("Riwayat notifikasi sementara",NotificationOptions.KEY_HISTORY,false) {
            if(!it) NotificationOptions.clearHistory()
        })
        style.addView(text("Maks. 20 item di RAM; tidak disimpan ke disk. Dihapus saat layanan terputus.",12f,muted))
        style.addView(button("Lihat riwayat",false) {
            if(!PermissionState.listenerGranted(this)) { NotificationOptions.clearHistory(); return@button }
            val rows=NotificationOptions.history()
            AlertDialog.Builder(this).setTitle("Riwayat sementara")
                .setMessage(if(rows.isEmpty()) "Belum ada notifikasi yang tersimpan." else rows.joinToString("\n\n"))
                .setNegativeButton("Tutup",null).setPositiveButton("Hapus") { _,_ -> NotificationOptions.clearHistory() }.show()
        },lp(6))
        style.addView(text("Sentuh bar untuk membuka antrean, lalu pilih Balas langsung jika tersedia.", 12f, muted), lp(6))
        style.addView(button("Matikan spanduk bawaan (panduan)", false) {
            AlertDialog.Builder(this).setTitle("Notifikasi tanpa spanduk")
                .setMessage("Pada itel P65: Pengaturan → Aplikasi → pilih aplikasi → Notifikasi → Spanduk OFF. Jangan mematikan Izinkan notifikasi, karena Dynamic Bar memerlukannya.")
                .setPositiveButton("Mengerti", null).show()
        }, lp(6))
        style.addView(switch("Tampilkan isi pesan", DynamicBarOverlay.KEY_MESSAGE, true) { NotificationOptions.clearHistory(); DynamicBarOverlay.dismiss() })
        style.addView(text("Bar otomatis disembunyikan saat layar terkunci.", 12f, muted), lp(5))
        style.addView(button("Reset posisi & durasi", false) {
            prefs.edit().putInt(DynamicBarOverlay.KEY_OFFSET_Y, 8)
                .putInt(DynamicBarOverlay.KEY_DURATION, 5).putInt(DynamicBarOverlay.KEY_OFFSET_X, 0).apply()
            recreate()
        }, lp(12))
        bar.addView(style, lp(10))


    }

    private fun buildWidget(widget: LinearLayout) {
        // Existing widgets are actual pin actions, not decorative unavailable controls.
        val samples = row()
        val clockTile = card()
        clockTile.addView(text("Jam digital", 12f, muted, true))
        clockTile.addView(TextClock(this).apply {
            format12Hour = "h:mm"; format24Hour = "HH:mm"
            textSize = 30f; setTextColor(white)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            maxLines = 1
        }, lp(7))
        clockTile.addView(button("Tambah", false) { pinWidget(ClockGlassWidget::class.java) }, lp(9))
        val batteryTile = card()
        batteryTile.addView(text("Baterai", 12f, muted, true))
        batteryPreview = text("—", 30f, white, true)
        batteryTile.addView(requireNotNull(batteryPreview), lp(7))
        batteryTile.addView(button("Tambah", false) { pinWidget(BatteryGlassWidget::class.java) }, lp(9))
        samples.addView(clockTile, weight())
        samples.addView(batteryTile, weight(10))
        widget.addView(samples, lp(16))
        section(widget, "Widget Liquid Glass", "Tambahkan widget asli ke layar utama itel P65.")
        val widgets = card()
        widgets.addView(button("Tambah widget jam digital", true) { pinWidget(ClockGlassWidget::class.java) })
        widgets.addView(button("Tambah widget tanggal", false) { pinWidget(DateGlassWidget::class.java) }, lp(7))
        widgets.addView(button("Tambah widget baterai", false) { pinWidget(BatteryGlassWidget::class.java) }, lp(7))
        widgets.addView(text("Jika tombol pin tidak didukung launcher, tahan layar utama, buka Widget, lalu pilih P65. Widget baterai bisa disentuh untuk refresh.", 12f, muted), lp(9))
        widget.addView(widgets, lp(10))


    }

    private fun buildStudio(studio: LinearLayout) {
        val studioCard = card()
        studioCard.addView(text("Live preview", 16f, white, true))
        addPreview(studioCard)
        studioCard.addView(text("Material", 14f, white, true), lp(16))
        val swatches = row()
        listOf(1,5,2).forEachIndexed { i, preset ->
            val tileAppearance = appearance().copy(theme = preset, customColor = null, wallpaperColor = null)
            val swatch = button(listOf("Crystal", "Aurora", "Midnight")[i], false) {
                prefs.edit().putInt(GlassAppearance.KEY_THEME,preset).remove(GlassAppearance.KEY_COLOR).putBoolean(GlassAppearance.KEY_WALLPAPER,false).apply()
                GlassWidgets.refreshAll(this)
                recreate()
            }.apply {
                background = LiquidGlassDrawable(resources.displayMetrics.density, tileAppearance.accent("UI"), tileAppearance, 16f)
                contentDescription = "Pilih tema ${GlassThemes.presets[preset].label}"
            }
            swatches.addView(swatch, weight(if (i==0) 0 else 6))
        }
        studioCard.addView(swatches, lp(8))
        val themeChoice = choice("Tema", GlassAppearance.KEY_THEME, GlassThemes.presets.map { it.label }, GlassAppearance.DEFAULT_THEME) {
            requestMaterialRefresh()
        }
        studioCard.addView(themeChoice, lp(10))
        val colorChoice = button("Pilih warna aksen kustom", false) { chooseColor() }
        studioCard.addView(colorChoice, lp(6))
        studioCard.addView(button("Gunakan warna bawaan tema", false) {
            prefs.edit().remove(GlassAppearance.KEY_COLOR).putBoolean(GlassAppearance.KEY_WALLPAPER,false).apply()
            GlassWidgets.refreshAll(this)
            recreate()
        }, lp(4))

        studioCard.addView(slider("Kepekatan kaca", GlassAppearance.KEY_OPACITY,
            GlassAppearance.DEFAULT_OPACITY, 100, GlassAppearance.MIN_OPACITY, "%") {
                requestMaterialRefresh()
            }, lp(10))
        studioCard.addView(slider("Kilau kaca", GlassAppearance.KEY_SHINE,
            GlassAppearance.DEFAULT_SHINE, 100, 0, "%") {
                requestMaterialRefresh()
            }, lp(4))
        studioCard.addView(button("Reset efek kaca", false) {
            prefs.edit().remove(GlassAppearance.KEY_OPACITY).remove(GlassAppearance.KEY_SHINE).remove(GlassAppearance.KEY_THEME).remove(GlassAppearance.KEY_COLOR).remove(GlassAppearance.KEY_QUALITY).remove(GlassAppearance.KEY_WALLPAPER).apply()
            GlassWidgets.refreshAll(this)
            recreate()
        }, lp(8))

        studioCard.addView(switch("Warna mengikuti wallpaper", GlassAppearance.KEY_WALLPAPER, false) {
            WallpaperAccent.invalidate()
            requestMaterialRefresh()
        }, lp(8))
        studioCard.addView(text("Mengambil palet warna yang dilaporkan Android. Warna HEX kustom diprioritaskan.", 12f, muted), lp(3))
        studioCard.addView(text("Kualitas grafis", 14f, white, true), lp(14))
        val qualityRow = row()
        val qualityButtons = mutableListOf<Button>()
        fun updateQualityButtons() {
            val selected = GlassQuality.from(prefs.getInt(GlassAppearance.KEY_QUALITY,1)).ordinal
            qualityButtons.forEachIndexed { index, control ->
                val active = index == selected
                control.isSelected = active
                control.setTextColor(if (active) Color.rgb(8,31,42) else white)
                control.background = shape(if (active) Color.rgb(159,224,244) else Color.argb(42,168,205,236), 13)
            }
        }
        GlassQuality.values().forEachIndexed { index, quality ->
            val qualityButton = button(quality.label, false) {
                prefs.edit().putInt(GlassAppearance.KEY_QUALITY,index).apply()
                updateQualityButtons()
                requestMaterialRefresh()
                if(Performance.eco(prefs,this) && index != 0) Toast.makeText(this,"Eco aktif: kualitas efektif Lite.",Toast.LENGTH_SHORT).show()
            }
            qualityButtons.add(qualityButton)
            qualityRow.addView(qualityButton, weight(if(index==0) 0 else 5))
        }
        studioCard.addView(qualityRow, lp(8))
        updateQualityButtons()
        studioCard.addView(text("Lite: lapisan minimal • Balanced: pantulan & rim • Ultra: kilau tambahan. Eco Mode memaksa Lite hingga dinonaktifkan.", 12f, muted), lp(4))
        studio.addView(studioCard, lp(16))

    }

    private fun buildOther(other: LinearLayout) {
        section(other,"Performa","Eco default aktif di Alpha 2, untuk mengurangi efek visual dan polling. Bisa dimatikan.")
        val powerCard=card()
        powerCard.addView(switch("Liquid Eco Mode",Performance.KEY_ECO,true) {
            requestMaterialRefresh()
            DynamicBarOverlay.dismiss()
        })
        powerCard.addView(switch("Game Mode (jeda manual)",Performance.KEY_GAME,false) { if(it) DynamicBarOverlay.dismiss() })
        powerCard.addView(text("Eco memakai material Lite, menonaktifkan spring dan mengurangi pemeriksaan overlay. Android Battery Saver juga mengaktifkan Eco sementara.",12f,muted))
        powerCard.addView(button("Pusat pembaruan",true) { startActivity(Intent(this,UpdaterActivity::class.java)) },lp(8))
        powerCard.addView(button("Backup pengaturan",false) { chooseBackup(true) },lp(7))
        powerCard.addView(button("Restore pengaturan",false) { chooseBackup(false) },lp(6))
        powerCard.addView(text("Backup JSON menyimpan pengaturan dan filter aplikasi, tanpa isi notifikasi, foto wallpaper atau izin Android.",12f,muted),lp(5))
        other.addView(powerCard,lp(10))
        section(other, "Izin & koneksi", "Dua izin diperlukan untuk menampilkan notifikasi dari aplikasi lain.")
        overlayStatus = text("", 13f, amber, true)
        other.addView(permissionCard(
            "Tampil di atas aplikasi", "Menampilkan kartu notifikasi di luar aplikasi. Pada Android 11+, pilih P65 Liquid Suite dari daftar izin.",
            requireNotNull(overlayStatus), "Buka pengaturan overlay"
        ) {
            val action = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                else Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            openSettings(action, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), appInfo())
        }, lp(10))

        listenerStatus = text("", 13f, amber, true)
        other.addView(permissionCard(
            "Akses notifikasi", "Memproses notifikasi aplikasi yang kamu pilih secara lokal. Isi dan antrean pesan hanya berada di memori.",
            requireNotNull(listenerStatus), "Buka akses notifikasi"
        ) { openListenerSettings() }, lp(10))
        reconnect = button("Sambungkan ulang layanan", false) {
            val ok = PermissionState.reconnect(this)
            Toast.makeText(this, if (ok) "Permintaan koneksi dikirim. Tunggu status layanan." else "Berikan akses notifikasi terlebih dahulu.", Toast.LENGTH_LONG).show()
            updateStatuses()
        }
        other.addView(requireNotNull(reconnect), lp(10))
        other.addView(button("Tampilkan daftar akses notifikasi", false) {
            openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), appInfo())
        }, lp(6))

        if (Build.VERSION.SDK_INT >= 33) {
            val help = card()
            help.addView(text("Jika opsi akses dinonaktifkan", 15f, white, true))
            help.addView(text("Android dapat membatasi akses aplikasi yang dipasang dari APK. Buka Info aplikasi dan baca pesan keamanan Android. Berikan izin hanya jika Anda mempercayai sumber aplikasi.", 13f, muted), lp(7))
            help.addView(button("Buka info aplikasi", false) { openSettings(appInfo(), Intent(Settings.ACTION_SETTINGS)) }, lp(10))
            other.addView(help, lp(10))
        }

        section(other, "Live Activity", "Informasi perangkat dan aktivitas singkat di Dynamic Bar.")
        val live = card()
        liveAnchor = live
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
        live.addView(button("Monitor suhu baterai & RAM",false) { LiveActivities.deviceSnapshot(this) },lp(5))
        live.addView(button("Lihat volume & perangkat audio",false) { LiveActivities.audioSnapshot(this) },lp(5))
        live.addView(button("Lihat kecepatan jaringan",false) { LiveActivities.networkSpeed(this) },lp(5))
        live.addView(text("Monitor suhu dan audio berupa snapshot; kecepatan jaringan diperbarui hanya saat bar aktif.",12f,muted),lp(5))
        live.addView(text("Timer dan stopwatch berjalan selama proses aplikasi aktif. Kontrol musik mengikuti MediaSession aplikasi pemutar yang sedang aktif.", 12f, muted), lp(8))
        other.addView(live, lp(10))

        section(other, "Liquid Clock", "Jam kustom di atas wallpaper layar utama atau layar kunci jika didukung itel OS.")
        val clockCard = card()
        clockCard.addView(text("Clock Wallpaper Studio", 18f, white, true))
        clockCard.addView(text("Pilih wallpaper biasa dan gunakan Smart Depth untuk mendeteksi subjek sekali saja.", 13f, muted), lp(7))
        clockCard.addView(button("Buka editor jam wallpaper", true) {
            startActivity(Intent(this, ClockEditorActivity::class.java))
        }, lp(12))
        other.addView(clockCard, lp(10))
        section(other, "Diagnostik", "Status perangkat dan layanan.")
        val diag = card()
        diagnostic = text("", 13f, muted)
        diag.addView(requireNotNull(diagnostic))
        diag.addView(button("Pengaturan baterai perangkat", false) {
            openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appInfo())
        }, lp(12))
        diag.addView(text("Jika layanan sering terputus, periksa pembatasan baterai dan aktivitas latar belakang di Info aplikasi.", 12f, muted), lp(8))
        other.addView(diag, lp(10))

        other.addView(text("P65 Liquid Suite  •  ${Updater.versionName(this)}", 12f, muted).apply { gravity = Gravity.CENTER }, lp(20))

    }

    private var liveAnchor: View? = null

    private fun page(parent: FrameLayout, title: String, subtitle: String): LinearLayout {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
        }
        val content = column().apply {
            setPadding(dp(18), dp(22), dp(18), dp(24))
            val heading = row()
            val titles = column()
            titles.addView(text(title, 30f, white, true))
            titles.addView(text(subtitle, 13f, muted), lp(4))
            heading.addView(titles, weight())
            if (title == "Liquid Suite") heading.addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_launcher)
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(54),dp(54)).apply { leftMargin = dp(10) })
            addView(heading)
        }
        scroll.addView(content, android.view.ViewGroup.LayoutParams(-1,-2))
        parent.addView(scroll, FrameLayout.LayoutParams(-1,-1))
        pageViews.add(scroll)
        pageRoots.add(content)
        return content
    }

    private fun selectPage(index: Int) {
        currentPage = index.coerceIn(0,pageViews.lastIndex)
        if (builtPage != currentPage) {
            if (builtPage >= 0) {
                val old = pageRoots[builtPage]
                if(old.childCount>1) old.removeViews(1,old.childCount-1)
            }
            previewHosts.clear(); glassPreviews.clear(); previewBackdrops.clear(); glassCards.clear()
            summary=null;overlayStatus=null;listenerStatus=null;diagnostic=null;reconnect=null;batteryPreview=null;liveAnchor=null
            val selectedRoot=pageRoots[currentPage]
            when(currentPage) {
                0 -> buildHome(selectedRoot)
                1 -> buildBar(selectedRoot)
                2 -> buildWidget(selectedRoot)
                3 -> buildStudio(selectedRoot)
                4 -> buildOther(selectedRoot)
            }
            builtPage=currentPage
            refreshGlassPreview(previewType)
            pageViews[currentPage].scrollTo(0,0)
            updateStatuses()
            refreshBattery()
        }
        pageViews.forEachIndexed { i, page -> page.visibility = if (i == currentPage) View.VISIBLE else View.GONE }
        navItems.forEachIndexed { i, tab ->
            val selected = i == currentPage
            tab.isSelected = selected
            tab.background = if (selected) shape(Color.argb(86,117,164,221), 18, Color.argb(110,207,238,255)) else null
            (tab.getChildAt(0) as SuiteNavIcon).setActive(selected)
            (tab.getChildAt(1) as TextView).setTextColor(if (selected) white else muted)
        }
    }

    private fun quickTile(label: String, description: String, target: Int) = card().apply {
        setPadding(dp(10),dp(13),dp(10),dp(13))
        addView(SuiteNavIcon(this@MainActivity, target).apply { setActive(true) }, LinearLayout.LayoutParams(dp(25),dp(25)))
        addView(text(label, 15f, white, true), lp(8))
        addView(text(description, 11f, muted), lp(3))
        isFocusable = true
        setOnClickListener { selectPage(target) }
    }

    private fun addPreview(parent: LinearLayout) {
        val phone = column().apply {
            background = LiquidBackdrop(appearance().accent("UI"))
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0,0,view.width,view.height,dp(19).toFloat())
                }
            }
            setPadding(dp(7),dp(9),dp(7),dp(13))
        }
        val camera = View(this).apply {
            background = shape(Color.rgb(7,13,21), 12, Color.argb(130,205,236,255))
        }
        phone.addView(camera, LinearLayout.LayoutParams(dp(12),dp(12)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val host = column()
        previewBackdrops.add(phone)
        previewHosts.add(host)
        phone.addView(host, lp(7))
        parent.addView(phone, lp(9))
    }

    private fun appearance() = GlassAppearance.load(prefs, this)
    private fun material(radius: Float): LiquidGlassDrawable {
        val style = appearance()
        return LiquidGlassDrawable(resources.displayMetrics.density, style.accent("UI"), style, radius, panel = true)
    }

    private fun requestMaterialRefresh() {
        handler.removeCallbacks(pendingMaterial)
        handler.postDelayed(pendingMaterial, 50)
        handler.removeCallbacks(pendingWidgetRefresh)
        widgetRefreshPending = true
        handler.postDelayed(pendingWidgetRefresh, 380)
    }

    private fun refreshMaterials() {
        val style = appearance()
        shell.background = LiquidBackdrop(style.accent("UI"))
        nav.background = material(25f)
        glassCards.forEach { it.background = LiquidGlassDrawable(resources.displayMetrics.density, style.accent("UI"), style, 23f, panel = true) }
        previewBackdrops.forEach { it.background = LiquidBackdrop(style.accent("UI")) }
        glassPreviews.forEach { it.updateAppearance(style) }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (currentPage != 0) selectPage(0) else super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", currentPage)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        handler.removeCallbacks(pendingMaterial)
        handler.removeCallbacks(pendingWidgetRefresh)
        handler.removeCallbacks(refresh)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        WallpaperAccent.invalidate()
        if (::shell.isInitialized) refreshMaterials()
        refreshBattery()
        resumed=true
        Updater.maybeCheck(this) { resumed }
        if (PermissionState.listenerGranted(this) && !BarState.connected) PermissionState.reconnect(this)
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    private fun refreshBattery() {
        if (batteryPreview != null) {
            val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val total = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
            batteryPreview?.text = if (level >= 0 && total > 0) "${(level*100/total).coerceIn(0,100)}%" else "—"
        }
    }

    override fun onPause() {
        resumed=false
        if (widgetRefreshPending) {
            widgetRefreshPending = false
            handler.removeCallbacks(pendingWidgetRefresh)
            GlassWidgets.refreshAll(this)
        }
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    private fun updateStatuses() {
        val overlay = Settings.canDrawOverlays(this)
        val granted = PermissionState.listenerGranted(this)
        val connected = granted && BarState.connected
        overlayStatus?.text = if (overlay) "✓  Izin diberikan" else "○  Belum diberikan"
        overlayStatus?.setTextColor(if (overlay) mint else amber)
        listenerStatus?.text = when {
            connected -> "✓  Izin diberikan • Layanan terhubung"
            granted -> "◷  Izin diberikan • Menunggu koneksi"
            else -> "○  Belum diberikan"
        }
        listenerStatus?.setTextColor(if (connected) mint else amber)
        val enabled = prefs.getBoolean(DynamicBarOverlay.KEY_ENABLED, true)
        summary?.text = when {
            prefs.getBoolean(Performance.KEY_GAME,false) -> "Game Mode aktif • Bar dijeda"
            !enabled -> "Dynamic Bar dijeda"
            overlay && connected -> "●  Dynamic Bar siap digunakan"
            overlay && granted -> "◷  Izin lengkap • Menunggu layanan"
            else -> "◷  Perlu penyiapan • ${listOf(overlay, granted).count { it }}/2 izin"
        }
        summary?.setTextColor(if (enabled && overlay && connected) mint else amber)
        reconnect?.isEnabled = granted && !connected
        reconnect?.alpha = if (reconnect?.isEnabled == true) 1f else 0.45f
        diagnostic?.text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nOverlay: ${if (overlay) "Diizinkan" else "Tidak diizinkan"}\nListener: ${if (connected) "Terhubung" else "Belum terhubung"}\nHasil overlay: ${BarState.lastOverlay}"
    }

    private fun refreshGlassPreview(type: String) {
        previewType = type
        glassPreviews.clear()
        val style = appearance()
        previewHosts.forEach { host ->
            val card = GlassNotificationView(this, type, if (type == "IG") "Instagram" else "WhatsApp",
                if (type == "IG") "Nadia" else "Rizki",
                if (type == "IG") "Hai! Aku baru kirim foto." else "Nanti kabari ya", style)
            host.removeAllViews()
            host.addView(card, lp().apply { gravity = Gravity.CENTER_HORIZONTAL })
            host.post {
                if (card.parent === host && host.width > 0) card.layoutParams = LinearLayout.LayoutParams(
                    (host.width * Performance.width(prefs)/100).coerceAtLeast(dp(110)),-2).apply { gravity=Gravity.CENTER_HORIZONTAL }
            }
            glassPreviews.add(card)
        }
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

    private fun choice(label: String, key: String, options: List<String>, default: Int = 0, changed: (Int) -> Unit): Button {
        val selected = prefs.getInt(key, default).coerceIn(0, options.lastIndex)
        val b = button("$label  •  ${options[selected]}", false) {}
        b.setOnClickListener {
            AlertDialog.Builder(this).setTitle(label)
                .setSingleChoiceItems(options.toTypedArray(), prefs.getInt(key, default).coerceIn(0, options.lastIndex)) { dialog, which ->
                    prefs.edit().putInt(key, which).apply()
                    b.text = "$label  •  ${options[which]}"
                    changed(which); dialog.dismiss()
                }.setNegativeButton("Batal", null).show()
        }
        return b
    }

    @Suppress("DEPRECATION")
    private fun chooseBackup(export: Boolean) {
        try {
            val intent=Intent(if(export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
            if(export) intent.putExtra(Intent.EXTRA_TITLE,"p65-settings.json")
            startActivityForResult(intent,if(export) 3301 else 3302)
        } catch (_:RuntimeException) { Toast.makeText(this,"Pemilih dokumen tidak tersedia.",Toast.LENGTH_LONG).show() }
    }
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK || requestCode !in listOf(3301,3302)) return
        val uri=data?.data ?: return
        if(requestCode==3301) Thread {
            val result=runCatching { SettingsBackup.write(applicationContext,uri) }
            runOnUiThread { if(!isFinishing && !isDestroyed) Toast.makeText(this,if(result.isSuccess)"Backup disimpan." else "Backup gagal.",Toast.LENGTH_LONG).show() }
        }.start() else AlertDialog.Builder(this).setTitle("Pulihkan pengaturan?")
            .setMessage("Pengaturan saat ini akan diperbarui dari file JSON. Izin Android dan data notifikasi tidak dipulihkan.")
            .setNegativeButton("Batal",null).setPositiveButton("Pulihkan") { _,_ ->
                Thread {
                    val result=runCatching { SettingsBackup.read(applicationContext,uri) }
                    runOnUiThread {
                        if(!isFinishing && !isDestroyed) {
                            if(result.isSuccess) { DynamicBarOverlay.dismiss();GlassWidgets.refreshAll(this);recreate() }
                            else Toast.makeText(this,"Restore gagal: file tidak valid.",Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }.show()
    }

    private fun chooseColor() {
        val entry = EditText(this).apply {
            hint = "#36D9C5"
            setSingleLine()
            val current = appearance().customColor
            if (current != null) setText(String.format("#%06X", current and 0xFFFFFF))
        }
        val dialog = AlertDialog.Builder(this).setTitle("Warna aksen (HEX RGB)")
            .setView(entry).setNegativeButton("Batal", null).setPositiveButton("Terapkan", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val hex = entry.text.toString().trim().removePrefix("#")
                if (!hex.matches(Regex("[0-9a-fA-F]{6}"))) { entry.error = "Gunakan 6 digit HEX"; return@setOnClickListener }
                prefs.edit().putInt(GlassAppearance.KEY_COLOR, hex.toInt(16)).apply()
                requestMaterialRefresh()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun choosePriority() {
        val allowed=AppSources.selected(prefs)
        val apps=AppSources.catalog(this).filter { it.pkg in allowed }
        val selected=NotificationOptions.prioritized(prefs).toMutableSet()
        AlertDialog.Builder(this).setTitle("Prioritas notifikasi")
            .setMultiChoiceItems(apps.map { it.name }.toTypedArray(), apps.map { it.pkg in selected }.toBooleanArray()) { _,i,on ->
                if(on) selected.add(apps[i].pkg) else selected.remove(apps[i].pkg)
            }.setNegativeButton("Batal",null).setPositiveButton("Simpan") { _,_ ->
                prefs.edit().putStringSet(NotificationOptions.KEY_PRIORITY,selected.intersect(allowed)).apply()
            }.show()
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
                NotificationOptions.clearHistory()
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
        Toast.makeText(this, "Buka pengaturan Android dan cari P65 Liquid Suite secara manual.", Toast.LENGTH_LONG).show()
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
        background = material(23f)
        glassCards.add(this)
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
            shape(if (primary) Color.rgb(159, 224, 244) else Color.argb(48, 168, 205, 236), 16, if (primary) null else Color.argb(80,192,220,245)), null)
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
