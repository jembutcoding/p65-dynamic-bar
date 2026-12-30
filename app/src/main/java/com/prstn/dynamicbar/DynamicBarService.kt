package com.prstn.dynamicbar

import android.app.KeyguardManager
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Display
import android.view.Gravity
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.text.TextUtils
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

data class InboxItem(
    val key: String,
    val source: SourceApp,
    val sender: String,
    val message: String,
    val icon: Drawable?,
    val open: PendingIntent?,
    val reply: Notification.Action?,
    val avatar: Drawable? = null
)

class DynamicBarService : NotificationListenerService() {
    private val recent = LinkedHashMap<String, Long>()
    private var screenReceiverRegistered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> DynamicBarOverlay.dismiss()
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_LOW ->
                    context?.let { LiveActivities.battery(it, intent?.action.orEmpty()) }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        BarState.connected = true
        if (!screenReceiverRegistered) {
            try {
                val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                    addAction(Intent.ACTION_BATTERY_LOW)
                }
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                else registerReceiver(screenReceiver, filter)
                screenReceiverRegistered = true
            } catch (_: RuntimeException) { }
        }
    }
    override fun onListenerDisconnected() {
        BarState.connected = false
        recent.clear()
        NotificationOptions.clearHistory()
        DynamicBarOverlay.dismiss()
        unregisterScreenReceiver()
        super.onListenerDisconnected()
    }
    override fun onDestroy() {
        BarState.connected = false
        recent.clear()
        NotificationOptions.clearHistory()
        DynamicBarOverlay.dismiss()
        unregisterScreenReceiver()
        super.onDestroy()
    }
    private fun unregisterScreenReceiver() {
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenReceiver) } catch (_: RuntimeException) { }
            screenReceiverRegistered = false
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        val prefs = getSharedPreferences(DynamicBarOverlay.PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(Performance.KEY_GAME,false) || !prefs.getBoolean(DynamicBarOverlay.KEY_ENABLED, true) ||
            sbn.packageName !in AppSources.selected(prefs)) return
        if (DynamicBarOverlay.privateScreen(this)) return
        val n = sbn.notification ?: return
        if (sbn.isOngoing || n.category == Notification.CATEGORY_PROGRESS ||
            (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0 || n.visibility == Notification.VISIBILITY_SECRET) return
        val extras = n.extras ?: return
        val source = AppSources.info(this, sbn.packageName)
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            .ifEmpty { extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty() }
        if (sender.isEmpty() && message.isEmpty()) return
        if (message.equals("Checking for new messages", true) || message.equals("Memeriksa pesan baru", true)) return
        val now = SystemClock.elapsedRealtime()
        recent.entries.removeAll { now - it.value >= 2500L }
        val token = sbn.key + "|" + sender.hashCode() + "|" + message.hashCode()
        if (recent.containsKey(token)) return
        recent[token] = now
        if (recent.size > 64) recent.remove(recent.keys.first())
        val icon = try {
            packageManager.getApplicationIcon(sbn.packageName)
        } catch (_: Exception) {
            try { n.smallIcon?.loadDrawable(this) } catch (_: RuntimeException) { null }
        }
        val reply = n.actions?.firstOrNull { action ->
            val textInput = action.remoteInputs?.any { it.allowFreeFormInput } == true
            val isReply = if (Build.VERSION.SDK_INT >= 28) action.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY else false
            val label = action.title?.toString()?.lowercase().orEmpty()
            textInput && (isReply || label.contains("reply") || label.contains("balas"))
        }
        val avatar = if (prefs.getBoolean(NotificationOptions.KEY_AVATAR,false) && !Performance.eco(prefs,this) &&
            prefs.getBoolean(DynamicBarOverlay.KEY_MESSAGE,true)) {
            try { NotificationOptions.thumbnail(this,n.getLargeIcon()?.loadDrawable(this)) }
            catch (_:RuntimeException) { null }
        } else null
        val item=InboxItem(sbn.key,source,sender.ifEmpty { source.name },message,icon,n.contentIntent,reply,avatar)
        NotificationOptions.add(prefs,item)
        DynamicBarOverlay.enqueue(this,item)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.let { DynamicBarOverlay.removeSystemNotification(this, it.key) }
    }
}

object DynamicBarOverlay {
    const val PREFS_NAME = "p65_bar_prefs"
    const val KEY_OFFSET_Y = "offset_y_dp"
    const val KEY_OFFSET_X = "camera_x_dp"
    const val KEY_CAMERA = "camera_alignment"
    const val KEY_ANIMATION = "entry_animation"
    const val KEY_QUEUE = "queue_stays_visible"
    const val KEY_GESTURES = "gestures_enabled"
    const val KEY_HAPTIC = "gestures_haptic"
    const val KEY_ANIMATION_SPEED = "animation_ms"
    const val KEY_DURATION = "duration_s"
    const val KEY_ENABLED = "enabled"
    const val KEY_WA = "whatsapp_enabled"
    const val KEY_IG = "instagram_enabled"
    const val KEY_MESSAGE = "message_preview_enabled"
    val animationLabels = listOf("Pop-up dari kamera", "Meluncur ke kiri", "Meluncur ke kanan", "Melebar dari tengah", "Fade lembut")
    const val KEY_SPRING = "entry_spring_v3"

    private enum class Mode { HIDDEN, POPUP, COMPACT, EXPANDED, REPLY, LIVE }
    private val main = Handler(Looper.getMainLooper())
    private val queue = LinkedHashMap<String, InboxItem>()
    private val demo = LinkedHashMap<String, InboxItem>()
    private var demoMode = false
    private var mode = Mode.HIDDEN
    private var view: View? = null
    private var manager: WindowManager? = null
    private var hideTask: Runnable? = null
    private var privacyTask: Runnable? = null
    private var liveTask: Runnable? = null
    private var liveCard: LiveCard? = null
    private fun entries() = if (demoMode) demo else queue
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun privateScreen(context: Context): Boolean {
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        val awake = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        return locked || !awake
    }

    fun enqueue(context: Context, item: InboxItem) {
        val app = context.applicationContext
        main.post {
            if (privateScreen(app) || prefs(app).getBoolean(Performance.KEY_GAME,false) || !Settings.canDrawOverlays(app) || !prefs(app).getBoolean(KEY_ENABLED, true)) {
                clear(); return@post
            }
            queue[item.key] = item
            if (queue.size > 20) queue.remove(queue.keys.first())
            val prioritized=NotificationOptions.prioritized(prefs(app))
            if (item.source.pkg in prioritized && mode != Mode.EXPANDED && mode != Mode.REPLY) {
                val ordered=queue.values.sortedByDescending { it.source.pkg in prioritized }
                queue.clear();ordered.forEach { queue[it.key]=it }
            }
            if (mode == Mode.REPLY) return@post
            demoMode = false
            demo.clear()
            present(app, if (mode == Mode.EXPANDED) Mode.EXPANDED else Mode.POPUP, mode == Mode.HIDDEN)
        }
    }
    fun removeSystemNotification(context: Context, key: String) {
        val app = context.applicationContext
        main.post {
            if (queue.remove(key) == null || demoMode || mode == Mode.REPLY) return@post
            if (queue.isEmpty()) clear()
            else if (mode != Mode.HIDDEN) present(app, mode, false)
        }
    }
    fun show(context: Context, appType: String, appName: String, sender: String, message: String,
             isPreview: Boolean = true, onResult: ((String) -> Unit)? = null) {
        val app = context.applicationContext
        main.post {
            if (mode == Mode.REPLY) { onResult?.invoke("Selesaikan balasan dahulu."); return@post }
            queue.clear(); demo.clear()
            demoMode = true
            demo["demo"] = InboxItem("demo", SourceApp("demo", appName, appType), sender, message, null, null, null)
            present(app, Mode.POPUP, true, onResult)
        }
    }
    fun testQueue(context: Context) {
        val app = context.applicationContext
        main.post {
            if (mode == Mode.REPLY) return@post
            queue.clear(); demo.clear(); demoMode = true
            listOf(
                InboxItem("demo1", SourceApp("demo", "WhatsApp", "WA"), "Raka", "Sampai ketemu nanti!", null, null, null),
                InboxItem("demo2", SourceApp("demo", "Instagram", "IG"), "Nadia", "Mengirim foto.", null, null, null),
                InboxItem("demo3", SourceApp("demo", "Telegram", "TG"), "Fahri", "Ada waktu sebentar?", null, null, null)
            ).forEach { demo[it.key] = it }
            present(app, Mode.POPUP, true) { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
        }
    }
    fun showLive(context: Context, card: LiveCard, manual: Boolean) {
        val app = context.applicationContext
        main.post {
            if (privateScreen(app) || prefs(app).getBoolean(Performance.KEY_GAME,false) || !Settings.canDrawOverlays(app) || !prefs(app).getBoolean(KEY_ENABLED, true)) {
                if (manual) Toast.makeText(app, "Aktifkan Dynamic Bar dan izin overlay.", Toast.LENGTH_SHORT).show()
                return@post
            }
            if (mode != Mode.HIDDEN && mode != Mode.LIVE) {
                if (manual) Toast.makeText(app, "Tutup antrean notifikasi dahulu.", Toast.LENGTH_SHORT).show()
                return@post
            }
            if (card.requiresListener && !PermissionState.listenerGranted(app)) return@post
            liveCard = card
            present(app, Mode.LIVE, mode == Mode.HIDDEN)
        }
    }
    fun dismissLive(title: String) {
        main.post { if (mode == Mode.LIVE && liveCard?.title == title) clear() }
    }
    fun dismiss() { main.post { clear() } }
    private fun clear() {
        removeWindow()
        queue.clear(); demo.clear(); demoMode = false; liveCard = null
        mode = Mode.HIDDEN
    }
    private fun removeWindow() {
        hideTask?.let { main.removeCallbacks(it) }; hideTask = null
        privacyTask?.let { main.removeCallbacks(it) }; privacyTask = null
        liveTask?.let { main.removeCallbacks(it) }; liveTask = null
        val old = view
        val wm = manager
        view = null; manager = null
        old?.animate()?.cancel()
        if (old != null) try { wm?.removeViewImmediate(old) } catch (_: RuntimeException) { }
    }

    private fun present(app: Context, next: Mode, animate: Boolean, callback: ((String) -> Unit)? = null) {
        fun result(text: String) { BarState.lastOverlay = text; callback?.invoke(text) }
        if (prefs(app).getBoolean(Performance.KEY_GAME,false)) { clear(); result("Game Mode aktif; bar dijeda."); return }
        if (!Settings.canDrawOverlays(app)) { clear(); result("Gagal: izin overlay belum aktif."); return }
        if (privateScreen(app)) { clear(); result("Ditunda: layar mati atau terkunci."); return }
        if ((next == Mode.LIVE && liveCard == null) || (next != Mode.LIVE && entries().isEmpty())) { clear(); return }
        if (next != Mode.LIVE) liveCard = null
        val p = prefs(app)
        removeWindow()
        mode = next
        try {
            val context = if (Build.VERSION.SDK_INT >= 30) {
                val display = requireNotNull(app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY))
                app.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else app
            val wm = requireNotNull(context.getSystemService(WindowManager::class.java))
            val metrics = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics else null
            val screenWidth = metrics?.bounds?.width() ?: context.resources.displayMetrics.widthPixels
            val available = (screenWidth - dp(context, 12)).coerceAtLeast(dp(context, 160))
            val preferred = (screenWidth * Performance.width(p) / 100).coerceIn(minOf(dp(context, 188),available), available)
            val width = when(next) {
                Mode.COMPACT -> minOf(available, dp(context, 238))
                Mode.EXPANDED -> minOf(available, maxOf(preferred, dp(context, 300)))
                else -> preferred
            }
            val style = GlassAppearance.load(p, app)
            val content = when (next) {
                Mode.EXPANDED -> expanded(context, app, style)
                Mode.COMPACT -> compact(context, app, style)
                Mode.LIVE -> livePanel(context, requireNotNull(liveCard), style)
                else -> popup(context, app, style)
            }
            val camera = p.getBoolean(KEY_CAMERA, true)
            val cutout = if (Build.VERSION.SDK_INT >= 30 && camera) metrics?.windowInsets?.displayCutout?.boundingRects?.firstOrNull {
                it.top <= 0 && it.width() > 0
            } else null
            val autoX = cutout?.let { it.centerX() - screenWidth / 2 } ?: 0
            val horizontalRoom = ((screenWidth - width) / 2).coerceAtLeast(0)
            val params = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    (if (camera) WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN else 0),
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = (autoX + dp(context, p.getInt(KEY_OFFSET_X, 0).coerceIn(-60, 60))).coerceIn(-horizontalRoom, horizontalRoom)
                y = dp(context, p.getInt(KEY_OFFSET_Y, 8).coerceIn(0, 96))
                if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode =
                    if (camera) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
            if (animate) content.alpha = 0f
            try { wm.addView(content, params) } catch (e: RuntimeException) {
                if (!camera || content.isAttachedToWindow) throw e
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN.inv()
                if (Build.VERSION.SDK_INT >= 28) params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                wm.addView(content, params)
            }
            view = content; manager = wm
            if (animate) content.post {
                if (view === content) animateIn(content, p.getInt(KEY_ANIMATION, 0), context)
            }
            val timeout = when (next) {
                Mode.POPUP -> p.getInt(KEY_DURATION, 5).coerceIn(2, 10) * 1000L
                Mode.COMPACT -> 30000L
                Mode.EXPANDED -> 60000L
                Mode.LIVE -> liveCard?.timeoutMs ?: 8000L
                else -> 5000L
            }
            val task = Runnable {
                if (view !== content) return@Runnable
                if (next == Mode.POPUP && entries().size > 1 && p.getBoolean(KEY_QUEUE, true))
                    present(app, Mode.COMPACT, false)
                else closeAnimated(content)
            }
            hideTask = task; main.postDelayed(task, timeout)
            val guard = object : Runnable {
                override fun run() {
                    if (view !== content) return
                    if (privateScreen(app) || p.getBoolean(Performance.KEY_GAME,false) || !Settings.canDrawOverlays(app) ||
                        (!demoMode && (!p.getBoolean(KEY_ENABLED, true) ||
                            (next != Mode.LIVE || liveCard?.requiresListener == true) && !PermissionState.listenerGranted(app)))) clear()
                    else main.postDelayed(this, if (Performance.eco(p,app)) 850L else 450L)
                }
            }
            privacyTask = guard; main.post(guard)
            result("Overlay diterima WindowManager.")
        } catch (_: SecurityException) { clear(); result("Gagal: Android menolak akses overlay.") }
          catch (_: WindowManager.BadTokenException) { clear(); result("Gagal: window/token overlay ditolak Android.") }
          catch (_: RuntimeException) { clear(); result("Gagal: overlay tidak dapat ditampilkan.") }
    }

    private fun animateIn(target: View, selection: Int, context: Context) {
        target.pivotY = target.height * 0.28f
        target.pivotX = target.width / 2f
        target.scaleX = 1f; target.scaleY = 1f; target.translationX = 0f; target.translationY = 0f
        when (selection) {
            0 -> { target.scaleX = 0.25f; target.scaleY = 0.40f; target.translationY = -dp(context, 7).toFloat() }
            1 -> { target.pivotX = target.width * 0.85f; target.scaleX = 0.45f; target.translationX = dp(context, 35).toFloat() }
            2 -> { target.pivotX = target.width * 0.15f; target.scaleX = 0.45f; target.translationX = -dp(context, 35).toFloat() }
            3 -> { target.scaleX = 0.22f; target.scaleY = 0.85f }
        }
        target.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
            .setDuration(prefs(context).getInt(KEY_ANIMATION_SPEED, 370).coerceIn(180, 650).toLong())
            .setInterpolator(
                if (selection != 4 && prefs(context).getBoolean(KEY_SPRING, true) &&
                    !Performance.eco(prefs(context),context) && GlassQuality.from(prefs(context).getInt(GlassAppearance.KEY_QUALITY, 1)) != GlassQuality.LITE)
                    OvershootInterpolator(0.80f)
                else PathInterpolator(0.18f, 1f, 0.30f, 1f)
            ).start()
    }
    private fun closeAnimated(target: View) {
        if (view !== target) return
        target.animate().cancel()
        target.animate().alpha(0f).scaleX(0.45f).scaleY(0.75f).setDuration(190L).withEndAction {
            if (view === target) clear()
        }.start()
    }
    private fun removeLocal(app: Context, key: String) {
        entries().remove(key)
        if (entries().isEmpty()) clear() else present(app, mode, false)
    }
    private fun visibleText(app: Context, item: InboxItem) =
        if (prefs(app).getBoolean(KEY_MESSAGE, true)) item.sender to item.message else "Notifikasi baru" to "Isi pesan disembunyikan"

    private fun popup(c: Context, app: Context, style: GlassAppearance): View {
        val list = entries().values.toList()
        val first = list.first()
        val (title, msg) = visibleText(app, first)
        return LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val primary = GlassNotificationView(c, first.source.short, first.source.name, title, msg, style, if(prefs(app).getBoolean(KEY_MESSAGE,true)) first.avatar ?: first.icon else first.icon,
                onOpen = { present(app, Mode.EXPANDED, false) },
                onClose = if (list.size == 1) ({ _: View -> removeLocal(app, first.key) }) else null
            )
            attachGestures(primary, app, first)
            addView(primary, LinearLayout.LayoutParams(0, -2, 1f))
            if (list.size > 1 && (Performance.width(prefs(app)) >= 78)) {
                val side = LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4))
                    background = LiquidGlassDrawable(c.resources.displayMetrics.density, style.accent(first.source.short), style)
                    setOnClickListener { present(app, Mode.EXPANDED, false) }
                    contentDescription = "Buka antrean, ${list.size} notifikasi"
                }
                list.drop(1).take(if(Performance.width(prefs(app)) < 90) 1 else 2).forEach { item -> side.addView(queueIcon(c, item, style), LinearLayout.LayoutParams(dp(c, 32), dp(c, 32))) }
                if (list.size > (if(Performance.width(prefs(app)) < 90) 2 else 3)) side.addView(label(c, "+${list.size - (if(Performance.width(prefs(app)) < 90) 2 else 3)}", 12f, true).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(dp(c, 30), dp(c, 32)))
                addView(side, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(c, 4) })
            }
        }
    }
    private fun attachGestures(target: View, app: Context, item: InboxItem) {
        if (!prefs(app).getBoolean(KEY_GESTURES, true)) return
        fun haptic() {
            if (prefs(app).getBoolean(KEY_HAPTIC, true)) target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        val detector = GestureDetector(target.context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!target.isAttachedToWindow) return false
                haptic(); target.performClick(); return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!target.isAttachedToWindow) return false
                haptic()
                gestureAction(app,item,prefs(app).getInt(NotificationOptions.KEY_DOUBLE_TAP,0))
                return true
            }
            override fun onLongPress(e: MotionEvent) { if (target.isAttachedToWindow) { haptic(); gestureAction(app,item,prefs(app).getInt(NotificationOptions.KEY_LONG_PRESS,2)) } }
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || !target.isAttachedToWindow) return false
                val dx = e2.x - e1.x; val dy = e2.y - e1.y
                val limit = dp(target.context, 35)
                if (dy < -limit && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                    haptic(); clear(); return true
                }
                if (kotlin.math.abs(dx) > limit && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                    val q = entries()
                    if (q.size > 1) {
                        val data = q.values.toList()
                        val shifted = if (dx < 0) data.drop(1) + data.first() else listOf(data.last()) + data.dropLast(1)
                        q.clear(); shifted.forEach { q[it.key] = it }
                        haptic(); present(app, Mode.POPUP, false)
                    }
                    return true
                }
                return false
            }
        })
        target.setOnTouchListener { _, event -> detector.onTouchEvent(event); true }
    }

    private fun gestureAction(app: Context,item: InboxItem,action: Int) {
        if(privateScreen(app)){clear();return}
        if(demoMode){ present(app,Mode.EXPANDED,false);return }
        when(action.coerceIn(0,3)) {
            0 -> openItem(app,item.key)
            1 -> openLauncher(app,item)
            2 -> present(app,Mode.EXPANDED,false)
            3 -> clear()
        }
    }

    private fun livePanel(c: Context, card: LiveCard, style: GlassAppearance): View {
        val root = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10))
            background = LiquidGlassDrawable(c.resources.displayMetrics.density, style.accent("WA"), style)
        }
        val header = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        card.artwork?.let { art ->
            header.addView(ImageView(c).apply { setImageDrawable(art);scaleType=ImageView.ScaleType.CENTER_CROP },
                LinearLayout.LayoutParams(dp(c,40),dp(c,40)).apply { rightMargin=dp(c,8) })
        }
        header.addView(label(c, card.title, 13f, true).apply { setTextColor(style.accent("WA")) }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(action(c, "×") { clear() }, LinearLayout.LayoutParams(dp(c, 44), dp(c, 40)))
        root.addView(header)
        val detail = label(c, card.value(), if (card.title == "Now Playing") 15f else 25f, true).apply {
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        }
        root.addView(detail)
        if (card.actions.isNotEmpty()) {
            val controls = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            card.actions.forEach { a ->
                controls.addView(action(c, a.label) { a.run(); if (view === root) detail.text = card.value() },
                    LinearLayout.LayoutParams(0, dp(c, 44), 1f).apply { topMargin = dp(c, 8); rightMargin = dp(c, 3) })
            }
            root.addView(controls)
        }
        if(card.refreshMs > 0) {
            val interval=card.refreshMs.coerceAtLeast(1000L)
            val task=object:Runnable {
                override fun run() {
                    if(view !== root) return
                    detail.text=card.value()
                    main.postDelayed(this,interval)
                }
            }
            liveTask=task; main.postDelayed(task,interval)
        }
        return root
    }

    private fun compact(c: Context, app: Context, style: GlassAppearance): View {
        val list = entries().values.toList()
        return LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(c, 12), dp(c, 6), dp(c, 8), dp(c, 6))
            background = LiquidGlassDrawable(c.resources.displayMetrics.density, style.accent("WA"), style)
            list.take(3).forEach { addView(queueIcon(c, it, style), LinearLayout.LayoutParams(dp(c, 32), dp(c, 32))) }
            addView(label(c, "${list.size} pesan", 12f, true), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(c, 8) })
            addView(action(c, "×") { clear() }, LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)))
            setOnClickListener { present(app, Mode.EXPANDED, false) }
            contentDescription = "Buka ${list.size} notifikasi"
        }
    }
    private fun expanded(c: Context, app: Context, style: GlassAppearance): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12))
        background = LiquidGlassDrawable(c.resources.displayMetrics.density, style.accent("WA"), style)
        val header = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label(c, "${entries().size} notifikasi", 17f, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(action(c, "Tutup") { clear() }, LinearLayout.LayoutParams(dp(c, 75), dp(c, 40)))
        addView(header)
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        entries().values.toList().forEach { item ->
            val (title, msg) = visibleText(app, item)
            list.addView(GlassNotificationView(c, item.source.short, item.source.name, title, msg, style, if(prefs(app).getBoolean(KEY_MESSAGE,true)) item.avatar ?: item.icon else item.icon,
                onOpen = if (item.open != null) ({ _: View -> openItem(app, item.key) }) else null,
                onClose = { removeLocal(app, item.key) }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(c, 7) })
            val buttons = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            if (!demoMode) {
                if (item.open != null) buttons.addView(action(c, "Buka pesan") { openItem(app, item.key) }, LinearLayout.LayoutParams(0, dp(c, 44), 1f))
                buttons.addView(action(c, "Buka aplikasi") { openLauncher(app, item) }, LinearLayout.LayoutParams(0, dp(c, 44), 1f))
            }
            if (!demoMode && item.reply != null) buttons.addView(action(c, "Balas langsung") { beginReply(app, item.key) }, LinearLayout.LayoutParams(0, dp(c, 40), 1f))
            if (buttons.childCount > 0) list.addView(buttons)
        }
        addView(ScrollView(c).apply { addView(list); isFillViewport = false }, LinearLayout.LayoutParams(-1,
            minOf(dp(c, 350), dp(c, 130 * entries().size), (c.resources.displayMetrics.heightPixels * 0.50f).toInt())))
    }
    private fun queueIcon(c: Context, item: InboxItem, style: GlassAppearance): View {
        val bg = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(70, 255, 255, 255)) }
        return if (item.icon != null) ImageView(c).apply {
            background = bg; setImageDrawable(item.icon.constantState?.newDrawable()?.mutate() ?: item.icon)
            setPadding(dp(c, 5), dp(c, 5), dp(c, 5), dp(c, 5)); scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = item.source.name
        } else label(c, item.source.short, 10f, true).apply { background = bg; gravity = Gravity.CENTER; setTextColor(style.accent(item.source.short)) }
    }
    private fun label(c: Context, s: String, size: Float, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(Color.WHITE)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun action(c: Context, s: String, click: () -> Unit) = label(c, s, 12f, true).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { cornerRadius = dp(c, 12).toFloat(); setColor(Color.argb(25, 255, 255, 255)) }
        setOnClickListener { click() }
    }
    private fun openItem(app: Context, key: String) {
        val item = entries()[key] ?: return
        if (privateScreen(app)) { clear(); return }
        if (demoMode || view?.isAttachedToWindow != true) return
        val pending = item.open
        if (pending == null || pending.creatorPackage != item.source.pkg) {
            openLauncher(app,item)
            return
        }
        try {
            // Only on direct user interaction with a visible notification.
            val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            pending.send(app,0,null,null,null,null,options)
            // A successful dispatch does not prove that the OEM allowed the activity launch.
            // Keep the queue available for the explicit app-launch fallback.
            Toast.makeText(app,"Permintaan buka pesan dikirim.",Toast.LENGTH_SHORT).show()
        } catch (_: PendingIntent.CanceledException) { openLauncher(app,item) }
          catch (_: RuntimeException) { openLauncher(app,item) }
    }
    private fun openLauncher(app: Context, item: InboxItem) {
        if (privateScreen(app) || demoMode || view?.isAttachedToWindow != true) return
        try {
            val intent = app.packageManager.getLaunchIntentForPackage(item.source.pkg)
            if (intent == null) {
                Toast.makeText(app,"Aplikasi tidak memiliki halaman utama yang dapat dibuka.",Toast.LENGTH_LONG).show()
                return
            }
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Toast.makeText(app,"Permintaan buka aplikasi dikirim.",Toast.LENGTH_SHORT).show()
        } catch (_: RuntimeException) {
            Toast.makeText(app,"Android membatasi pembukaan aplikasi. Buka aplikasi dari layar utama.",Toast.LENGTH_LONG).show()
        }
    }

    fun replyItem(context: Context, key: String): InboxItem? {
        if (mode != Mode.REPLY || privateScreen(context) || !PermissionState.listenerGranted(context) ||
            !prefs(context).getBoolean(KEY_ENABLED, true)) return null
        return queue[key]?.takeIf { it.reply != null && it.source.pkg in AppSources.selected(prefs(context)) }
    }
    private fun beginReply(app: Context, key: String) {
        val item = queue[key] ?: return
        if (item.reply == null || privateScreen(app) || !PermissionState.listenerGranted(app) ||
            item.source.pkg !in AppSources.selected(prefs(app))) return
        removeWindow(); mode = Mode.REPLY
        try {
            app.startActivity(Intent(app, ReplyActivity::class.java).putExtra("notification_key", key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Restore the queue if the OEM silently blocks launching the reply panel.
            main.postDelayed({
                if (mode == Mode.REPLY && !ReplyActivity.visible) {
                    present(app, Mode.EXPANDED, false)
                    Toast.makeText(app, "Panel balas dibatasi perangkat. Buka aplikasi asal.", Toast.LENGTH_SHORT).show()
                }
            }, 5000L)
        } catch (_: RuntimeException) {
            present(app, Mode.EXPANDED, false)
            Toast.makeText(app, "Buka aplikasi asal untuk membalas.", Toast.LENGTH_SHORT).show()
        }
    }
    fun sendReply(context: Context, key: String, text: String): Boolean {
        val item = replyItem(context, key) ?: return false
        val action = item.reply ?: return false
        val input = action.remoteInputs?.firstOrNull { it.allowFreeFormInput } ?: return false
        if (text.isBlank()) return false
        return try {
            val intent = Intent()
            RemoteInput.addResultsToIntent(arrayOf(input), intent, Bundle().apply { putCharSequence(input.resultKey, text) })
            if (Build.VERSION.SDK_INT >= 28) RemoteInput.setResultsSource(intent, RemoteInput.SOURCE_FREE_FORM_INPUT)
            action.actionIntent.send(context, 0, intent)
            queue.remove(key)
            true
        } catch (_: RuntimeException) { false } catch (_: PendingIntent.CanceledException) { false }
    }
    fun finishReply(context: Context, returnToQueue: Boolean) {
        val app = context.applicationContext
        main.post {
            if (mode != Mode.REPLY) return@post
            if (returnToQueue && queue.isNotEmpty() && !privateScreen(app) && PermissionState.listenerGranted(app)) {
                demoMode = false
                present(app, Mode.EXPANDED, false)
            } else clear()
        }
    }
    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
}
