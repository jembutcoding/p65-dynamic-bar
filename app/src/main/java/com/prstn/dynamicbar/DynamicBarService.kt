package com.prstn.dynamicbar

import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class DynamicBarService : NotificationListenerService() {
    private val recent = LinkedHashMap<String, Long>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        BarState.connected = true
    }

    override fun onListenerDisconnected() {
        BarState.connected = false
        recent.clear()
        DynamicBarOverlay.dismiss()
        // The user can request a rebind in the dashboard. No forced service loops.
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        BarState.connected = false
        recent.clear()
        DynamicBarOverlay.dismiss()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val isWa = sbn.packageName == "com.whatsapp" || sbn.packageName == "com.whatsapp.w4b"
        val isIg = sbn.packageName == "com.instagram.android"
        if (!isWa && !isIg) return
        val prefs = getSharedPreferences(DynamicBarOverlay.PREFS_NAME, MODE_PRIVATE)
        if (!prefs.getBoolean(DynamicBarOverlay.KEY_ENABLED, true)) return
        if (!prefs.getBoolean(if (isWa) DynamicBarOverlay.KEY_WA else DynamicBarOverlay.KEY_IG, true)) return

        val n = sbn.notification ?: return
        if (sbn.isOngoing || n.category == Notification.CATEGORY_PROGRESS ||
            (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0 || n.visibility == Notification.VISIBILITY_SECRET) return
        val extras = n.extras ?: return
        val appName = when (sbn.packageName) {
            "com.whatsapp.w4b" -> "WhatsApp Business"
            "com.whatsapp" -> "WhatsApp"
            else -> "Instagram"
        }
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            .ifEmpty { extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty() }
        if (sender.isEmpty() && message.isEmpty()) return
        if (message.equals("Checking for new messages", true) ||
            message.equals("Memeriksa pesan baru", true)) return

        // Deduplicate repeat callbacks, not distinct new messages; bounded, RAM only.
        val now = SystemClock.elapsedRealtime()
        recent.entries.removeAll { now - it.value >= 2500L }
        val key = sbn.key + "|" + sender.hashCode() + "|" + message.hashCode()
        if (recent.containsKey(key)) return
        recent[key] = now
        if (recent.size > 64) recent.remove(recent.keys.first())

        val icon = try { n.smallIcon?.loadDrawable(this) } catch (_: RuntimeException) { null }
        DynamicBarOverlay.show(
            context = this,
            appType = if (isWa) "WA" else "IG",
            appName = appName,
            sender = sender.ifEmpty { appName },
            message = message,
            contentIntent = n.contentIntent,
            icon = icon
        )
    }
}

object DynamicBarOverlay {
    const val PREFS_NAME = "p65_bar_prefs"
    const val KEY_OFFSET_Y = "offset_y_dp"
    const val KEY_DURATION = "duration_s"
    const val KEY_ENABLED = "enabled"
    const val KEY_WA = "whatsapp_enabled"
    const val KEY_IG = "instagram_enabled"
    const val KEY_MESSAGE = "message_preview_enabled"

    private val main = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var windowManager: WindowManager? = null
    private var hideTask: Runnable? = null
    private var privacyTask: Runnable? = null

    fun show(
        context: Context,
        appType: String,
        appName: String,
        sender: String,
        message: String,
        contentIntent: PendingIntent? = null,
        icon: Drawable? = null,
        isPreview: Boolean = false,
        onResult: ((String) -> Unit)? = null
    ) {
        val app = context.applicationContext
        main.post {
            fun result(text: String) {
                BarState.lastOverlay = text
                onResult?.invoke(text)
            }
            if (!Settings.canDrawOverlays(app)) {
                result("Gagal: izin overlay belum aktif.")
                return@post
            }
            if (privateScreen(app)) {
                result("Ditunda: layar mati atau terkunci.")
                return@post
            }
            val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!isPreview && !prefs.getBoolean(KEY_ENABLED, true)) return@post
            removeImmediately()
            try {
                val windowContext = if (Build.VERSION.SDK_INT >= 30) {
                    val display = requireNotNull(app.getSystemService(DisplayManager::class.java)
                        ?.getDisplay(Display.DEFAULT_DISPLAY))
                    app.createDisplayContext(display).createWindowContext(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null
                    )
                } else app
                val wm = requireNotNull(windowContext.getSystemService(WindowManager::class.java))
                val screenWidth = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.width()
                    else windowContext.resources.displayMetrics.widthPixels
                val reserved = dp(windowContext, 24)
                val available = (screenWidth - reserved).coerceAtLeast(dp(windowContext, 160))
                val width = minOf(available, dp(windowContext, 360))
                val showContent = prefs.getBoolean(KEY_MESSAGE, true)
                val pill = buildPill(
                    windowContext, appType, appName,
                    if (showContent) sender else "Notifikasi baru",
                    if (showContent) message else "Isi pesan disembunyikan",
                    contentIntent, icon
                )
                val params = WindowManager.LayoutParams(
                    width, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = dp(windowContext, prefs.getInt(KEY_OFFSET_Y, 8).coerceIn(0, 96))
                    if (Build.VERSION.SDK_INT >= 28) {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                wm.addView(pill, params)
                currentView = pill
                windowManager = wm
                pill.alpha = 0f
                pill.scaleX = 0.83f
                pill.scaleY = 0.83f
                pill.translationY = -dp(windowContext, 10).toFloat()
                pill.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(230L).setInterpolator(DecelerateInterpolator()).start()

                val hide = Runnable { hideAnimated(pill) }
                hideTask = hide
                main.postDelayed(hide, prefs.getInt(KEY_DURATION, 5).coerceIn(2, 10) * 1000L)
                val guard = object : Runnable {
                    override fun run() {
                        if (currentView !== pill) return
                        if (privateScreen(app) || !Settings.canDrawOverlays(app)) removeImmediately()
                        else main.postDelayed(this, 150)
                    }
                }
                privacyTask = guard
                main.post(guard)
                result("Overlay diterima WindowManager.")
            } catch (_: SecurityException) {
                removeImmediately()
                result("Gagal: Android menolak akses overlay.")
            } catch (_: WindowManager.BadTokenException) {
                removeImmediately()
                result("Gagal: window/token overlay ditolak Android.")
            } catch (_: RuntimeException) {
                removeImmediately()
                result("Gagal: overlay tidak dapat ditampilkan.")
            }
        }
    }

    private fun privateScreen(context: Context): Boolean {
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        val awake = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        return locked || !awake
    }

    private fun buildPill(
        context: Context,
        appType: String,
        appName: String,
        sender: String,
        message: String,
        pending: PendingIntent?,
        icon: Drawable?
    ): View {
        val accent = Color.parseColor(if (appType == "IG") "#F5A6CF" else "#68DFC5")
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#101820"))
                cornerRadius = dp(context, 27).toFloat()
                setStroke(dp(context, 1), Color.parseColor("#445663"))
            }
            setPadding(dp(context, 12), dp(context, 10), dp(context, 8), dp(context, 10))
            elevation = dp(context, 12).toFloat()
            if (pending != null) setOnClickListener {
                if (!privateScreen(context)) {
                    try { pending.send() } catch (_: PendingIntent.CanceledException) { }
                    catch (_: SecurityException) { }
                }
                hideAnimated(this)
            }
        }
        val avatarBg = GradientDrawable().apply {
            cornerRadius = dp(context, 14).toFloat()
            setColor(Color.parseColor(if (appType == "IG") "#47263E" else "#183A35"))
        }
        val avatar: View = if (icon != null) ImageView(context).apply {
            background = avatarBg
            setPadding(dp(context, 9), dp(context, 9), dp(context, 9), dp(context, 9))
            setImageDrawable(icon)
            setColorFilter(accent)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = appName
        } else TextView(context).apply {
            text = appType; textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent); gravity = Gravity.CENTER
            background = avatarBg
        }
        root.addView(avatar, LinearLayout.LayoutParams(dp(context, 40), dp(context, 40)))
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 11), 0, dp(context, 5), 0)
        }
        fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        content.addView(label(appName, 11f, accent, true))
        content.addView(label(sender, 15f, Color.WHITE, true))
        if (message.isNotBlank()) content.addView(label(message, 13f, Color.parseColor("#C1D0D8")).apply {
            maxLines = 2
        })
        root.addView(content, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(TextView(context).apply {
            text = "×"
            textSize = 23f
            contentDescription = "Tutup notifikasi"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#B2C0C9"))
            setOnClickListener { hideAnimated(root) }
        }, LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)))
        return root
    }

    fun dismiss() {
        main.post { removeImmediately() }
    }

    private fun cancelTasks() {
        hideTask?.let { main.removeCallbacks(it) }
        privacyTask?.let { main.removeCallbacks(it) }
        hideTask = null
        privacyTask = null
    }

    private fun hideAnimated(target: View) {
        if (currentView !== target) return
        hideTask?.let { main.removeCallbacks(it) }
        hideTask = null
        // Keep the privacy guard active until the window is fully removed.
        target.animate().cancel()
        target.animate().alpha(0f).scaleX(0.87f).scaleY(0.87f)
            .setDuration(160L).withEndAction {
                if (currentView === target) removeImmediately()
            }.start()
    }

    private fun removeImmediately() {
        cancelTasks()
        val target = currentView
        val wm = windowManager
        currentView = null
        windowManager = null
        if (target != null) {
            target.animate().cancel()
            try { wm?.removeViewImmediate(target) } catch (_: RuntimeException) { }
        }
    }

    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
}
