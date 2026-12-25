package com.prstn.dynamicbar

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

class DynamicBarService : NotificationListenerService() {

    private val allowedPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.instagram.android"
    )

    private var lastKey = ""
    private var lastTime = 0L

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (!allowedPackages.contains(pkg)) return

        val notification = sbn.notification ?: return

        // Lewati notifikasi ongoing, progress bar, atau ringkasan grup
        if (sbn.isOngoing) return
        if (notification.category == Notification.CATEGORY_PROGRESS) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (sender.isEmpty() && message.isEmpty()) return

        // Lewati teks sinkronisasi bawaan WA
        if (message.equals("Checking for new messages", ignoreCase = true) ||
            message.equals("Memeriksa pesan baru", ignoreCase = true)
        ) return

        // Cegah duplikat spam dalam 2 detik
        val now = System.currentTimeMillis()
        val currentKey = "$pkg|$sender|$message"
        if (currentKey == lastKey && now - lastTime < 2000L) return
        lastKey = currentKey
        lastTime = now

        val isWa = pkg.startsWith("com.whatsapp")
        val appType = if (isWa) "WA" else "IG"
        val appName = if (isWa) "WhatsApp" else "Instagram"

        DynamicBarOverlay.show(
            context = this,
            appType = appType,
            appName = appName,
            sender = if (sender.isNotEmpty()) sender else appName,
            message = message,
            contentIntent = notification.contentIntent
        )
    }
}

object DynamicBarOverlay {

    const val PREFS_NAME = "p65_bar_prefs"
    const val KEY_OFFSET_Y = "offset_y_dp"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var hideRunnable: Runnable? = null

    fun show(
        context: Context,
        appType: String,
        appName: String,
        sender: String,
        message: String,
        contentIntent: PendingIntent? = null
    ) {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) return

        mainHandler.post {
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            removeImmediately(wm)

            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val offsetDp = prefs.getInt(KEY_OFFSET_Y, 8)
            val screenWidth = appContext.resources.displayMetrics.widthPixels

            val pill = buildPillView(appContext, wm, screenWidth, appType, appName, sender, message, contentIntent)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(appContext, offsetDp)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            try {
                wm.addView(pill, params)
                currentView = pill

                pill.alpha = 0f
                pill.scaleX = 0.45f
                pill.scaleY = 0.65f
                pill.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(280L)
                    .setInterpolator(OvershootInterpolator(1.15f))
                    .start()

                val runnable = Runnable { hideAnimated(wm, pill) }
                hideRunnable = runnable
                mainHandler.postDelayed(runnable, 4500L)
            } catch (_: Exception) {
                currentView = null
            }
        }
    }

    private fun buildPillView(
        context: Context,
        wm: WindowManager,
        screenWidth: Int,
        appType: String,
        appName: String,
        sender: String,
        message: String,
        contentIntent: PendingIntent?
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumWidth = dp(context, 230)
            setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9))
            elevation = dp(context, 10).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 30).toFloat()
                setColor(Color.parseColor("#08080A"))
                setStroke(dp(context, 1), Color.parseColor("#2E2E36"))
            }
            setOnClickListener {
                try {
                    contentIntent?.send()
                } catch (_: Exception) {
                }
                hideAnimated(wm, this)
            }
        }

        // Badge ikon bulat WA / IG
        val badgeBg = if (appType == "IG") {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#F58529"),
                    Color.parseColor("#DD2A7B"),
                    Color.parseColor("#8134AF")
                )
            ).apply { shape = GradientDrawable.OVAL }
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (appType == "WA") Color.parseColor("#25D366") else Color.parseColor("#3B82F6"))
            }
        }

        val badge = TextView(context).apply {
            text = appType
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = badgeBg
            layoutParams = LinearLayout.LayoutParams(dp(context, 32), dp(context, 32))
        }
        root.addView(badge)

        // Kolom teks pengirim + isi pesan
        val maxTextWidth = (screenWidth * 0.62f).toInt()
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(context, 10), 0, dp(context, 8), 0)
            }
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val senderView = TextView(context).apply {
            text = sender
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            maxWidth = maxTextWidth
            ellipsize = TextUtils.TruncateAt.END
        }
        headerRow.addView(senderView)

        val tagView = TextView(context).apply {
            text = " • $appName"
            textSize = 10f
            setTextColor(Color.parseColor("#8E8E98"))
            maxLines = 1
        }
        headerRow.addView(tagView)
        textCol.addView(headerRow)

        if (message.isNotEmpty()) {
            val msgView = TextView(context).apply {
                text = message
                textSize = 12f
                setTextColor(Color.parseColor("#D4D4DC"))
                maxLines = 1
                maxWidth = maxTextWidth + dp(context, 40)
                ellipsize = TextUtils.TruncateAt.END
            }
            textCol.addView(msgView)
        }
        root.addView(textCol)

        // Tombol tutup cepat
        val closeBtn = TextView(context).apply {
            text = "×"
            textSize = 16f
            setTextColor(Color.parseColor("#9A9AA6"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(context, 24), dp(context, 24))
            setOnClickListener {
                hideAnimated(wm, root)
            }
        }
        root.addView(closeBtn)

        return root
    }

    private fun hideAnimated(wm: WindowManager, target: View) {
        if (currentView !== target) return
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable = null

        target.animate().cancel()
        target.animate()
            .alpha(0f)
            .scaleX(0.55f)
            .scaleY(0.65f)
            .setDuration(180L)
            .withEndAction {
                if (currentView === target) {
                    try {
                        wm.removeView(target)
                    } catch (_: Exception) {
                    }
                    currentView = null
                }
            }
            .start()
    }

    private fun removeImmediately(wm: WindowManager) {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRunnable = null
        currentView?.let { view ->
            view.animate().cancel()
            try {
                wm.removeView(view)
            } catch (_: Exception) {
            }
            currentView = null
        }
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }
}
