package com.prstn.dynamicbar

import android.content.Context
import android.app.ActivityManager
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.graphics.drawable.BitmapDrawable
import android.net.TrafficStats
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import java.util.Locale

data class LiveAction(val label: String, val run: () -> Unit)
data class LiveCard(
    val title: String,
    val value: () -> String,
    val actions: List<LiveAction> = emptyList(),
    val timeoutMs: Long = 8000L,
    val requiresListener: Boolean = false,
    val refreshMs: Long = 0L,
    val artwork: android.graphics.drawable.Drawable? = null
)

/** In-process live activities. Does not take a wake lock or run in the lock screen. */
object LiveActivities {
    const val KEY_POWER = "live_power"
    private val main = Handler(Looper.getMainLooper())
    private var timerEnd = 0L
    private var timerDone: Runnable? = null
    private var stopwatchStart = 0L
    private var stopwatchElapsed = 0L

    private fun format(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1000L
        val h = seconds / 3600
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, seconds / 60 % 60, seconds % 60)
        else String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
    }

    fun battery(context: Context, action: String = Intent.ACTION_POWER_CONNECTED, manual: Boolean = false) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE)
        if (!manual && !prefs.getBoolean(KEY_POWER, true)) return
        val state = try { app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: RuntimeException) { null }
        val level = state?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = state?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) "${(level * 100 / scale).coerceIn(0, 100)}%" else "Tidak tersedia"
        val status = state?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val title = when {
            action == Intent.ACTION_BATTERY_LOW -> "Baterai lemah"
            charging -> "Mengisi daya"
            manual -> "Baterai perangkat"
            else -> "Pengisian dihentikan"
        }
        DynamicBarOverlay.showLive(app, LiveCard(title, { pct }), manual)
    }

    fun startTimer(context: Context, minutes: Int) {
        val app = context.applicationContext
        timerDone?.let { main.removeCallbacks(it) }
        timerEnd = SystemClock.elapsedRealtime() + minutes.coerceIn(1, 120) * 60000L
        val expected = timerEnd
        val task = Runnable {
            if (timerEnd == expected) {
                timerEnd = 0L
                DynamicBarOverlay.showLive(app, LiveCard("Timer selesai", { "00:00" }, timeoutMs = 10000L), false)
            }
        }
        timerDone = task; main.postDelayed(task, minutes.coerceIn(1, 120) * 60000L)
        showTimer(app)
    }
    fun showTimer(context: Context) {
        val app = context.applicationContext
        if (timerEnd <= SystemClock.elapsedRealtime()) {
            Toast.makeText(app, "Belum ada timer aktif.", Toast.LENGTH_SHORT).show(); return
        }
        DynamicBarOverlay.showLive(app, LiveCard("Timer", { format(timerEnd - SystemClock.elapsedRealtime() + 999L) },
            listOf(LiveAction("Hentikan") { stopTimer() }), 60000L, refreshMs=1000L), true)
    }
    fun stopTimer() { timerDone?.let { main.removeCallbacks(it) }; timerDone = null; timerEnd = 0L; DynamicBarOverlay.dismissLive("Timer") }

    private fun stopwatchTime() = stopwatchElapsed + if (stopwatchStart > 0) SystemClock.elapsedRealtime() - stopwatchStart else 0L
    fun showStopwatch(context: Context) {
        val app = context.applicationContext
        DynamicBarOverlay.showLive(app, LiveCard("Stopwatch", { format(stopwatchTime()) },
            listOf(
                LiveAction("Mulai / jeda") {
                    if (stopwatchStart > 0) { stopwatchElapsed = stopwatchTime(); stopwatchStart = 0L }
                    else stopwatchStart = SystemClock.elapsedRealtime()
                },
                LiveAction("Reset") { stopwatchStart = 0L; stopwatchElapsed = 0L }
            ), 60000L, refreshMs=1000L), true)
    }

    fun deviceSnapshot(context: Context) {
        val app=context.applicationContext
        val state=try { app.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_:RuntimeException) { null }
        val raw=state?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE) ?: Int.MIN_VALUE
        val memory=ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        val used=if(memory.totalMem>0) ((memory.totalMem-memory.availMem)*100/memory.totalMem).coerceIn(0,100) else -1
        val temp=if(raw!=Int.MIN_VALUE) String.format(Locale.ROOT,"%.1f°C",raw/10f) else "—"
        DynamicBarOverlay.showLive(app,LiveCard("Monitor perangkat",{ "Suhu baterai $temp • RAM ${if(used>=0)"$used%" else "—"}" }),true)
    }
    fun audioSnapshot(context: Context) {
        val app=context.applicationContext
        val manager=app.getSystemService(AudioManager::class.java) ?: return
        val maximum=manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volume=manager.getStreamVolume(AudioManager.STREAM_MUSIC)*100/maximum
        val bluetooth=try { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        } } catch (_:RuntimeException) { false }
        DynamicBarOverlay.showLive(app,LiveCard("Audio",{ "Volume media $volume% • ${if(bluetooth)"Audio Bluetooth tersedia" else "Audio perangkat"}" }),true)
    }
    fun networkSpeed(context: Context) {
        val app=context.applicationContext
        var previous=TrafficStats.getTotalRxBytes()+TrafficStats.getTotalTxBytes()
        var at=SystemClock.elapsedRealtime()
        var rate="Mengukur…"
        DynamicBarOverlay.showLive(app,LiveCard("Kecepatan jaringan",{
            val now=SystemClock.elapsedRealtime()
            val rx=TrafficStats.getTotalRxBytes();val tx=TrafficStats.getTotalTxBytes()
            if(rx<0 || tx<0) "Tidak tersedia" else {
                val sum=rx+tx
                val elapsed=now-at
                if(elapsed>=900) {
                    val kbps=(sum-previous).coerceAtLeast(0)*1000.0/elapsed/1024.0
                    rate=String.format(Locale.ROOT,"%.1f KB/s total",kbps)
                    previous=sum;at=now
                }
                rate
            }
        },timeoutMs=20000L,refreshMs=2000L),true)
    }

    fun showMusic(context: Context) {
        val app = context.applicationContext
        if (!PermissionState.listenerGranted(app)) {
            Toast.makeText(app, "Aktifkan akses notifikasi terlebih dahulu.", Toast.LENGTH_LONG).show(); return
        }
        val sessions = try {
            app.getSystemService(MediaSessionManager::class.java)?.getActiveSessions(PermissionState.component(app)).orEmpty()
        } catch (_: RuntimeException) { emptyList() }
        val controller = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull()
        if (controller == null) {
            Toast.makeText(app, "Buka aplikasi musik dan putar lagu dahulu.", Toast.LENGTH_LONG).show(); return
        }
        fun detail(): String {
            return try {
                val metadata = controller.metadata
                val song = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Media aktif"
                val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
                val state = if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) "Memutar" else "Dijeda"
                "$song${if (artist.isNotBlank()) " • $artist" else ""} • $state"
            } catch (_: RuntimeException) { "Media tidak tersedia" }
        }
        val actions = controller.playbackState?.actions ?: 0L
        val controls = mutableListOf<LiveAction>()
        fun supports(flag: Long) = (actions and flag) != 0L
        if (supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) controls += LiveAction("Sebelumnya") {
            try { controller.transportControls.skipToPrevious() } catch (_: RuntimeException) { }
        }
        if (supports(PlaybackState.ACTION_PLAY_PAUSE) || supports(PlaybackState.ACTION_PLAY) || supports(PlaybackState.ACTION_PAUSE)) {
            controls += LiveAction("Play / pause") {
                try {
                    if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) controller.transportControls.pause()
                    else controller.transportControls.play()
                } catch (_: RuntimeException) { }
            }
        }
        if (supports(PlaybackState.ACTION_SKIP_TO_NEXT)) controls += LiveAction("Berikutnya") {
            try { controller.transportControls.skipToNext() } catch (_: RuntimeException) { }
        }
        val prefs=app.getSharedPreferences(DynamicBarOverlay.PREFS_NAME,Context.MODE_PRIVATE)
        val art=if(Performance.eco(prefs,app)) null else try {
            val bitmap=controller.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: controller.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            bitmap?.let { NotificationOptions.thumbnail(app,BitmapDrawable(app.resources,it)) }
        } catch (_:RuntimeException) { null }
        DynamicBarOverlay.showLive(app, LiveCard("Now Playing", { detail() }, controls, 30000L, true, 2000L,art), true)
    }
}
