package com.prstn.dynamicbar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.widget.RemoteViews
import android.graphics.Bitmap
import android.graphics.Canvas

object GlassWidgets {
    private val backgrounds = intArrayOf(
        R.drawable.widget_glass_0, R.drawable.widget_glass_1, R.drawable.widget_glass_2, R.drawable.widget_glass_3,
        R.drawable.widget_glass_4, R.drawable.widget_glass_5, R.drawable.widget_glass_6, R.drawable.widget_glass_7
    )
    fun refreshAll(context: Context) {
        val m = AppWidgetManager.getInstance(context)
        listOf(ClockGlassWidget::class.java, DateGlassWidget::class.java, BatteryGlassWidget::class.java).forEach {
            val provider = ComponentName(context, it)
            val ids = m.getAppWidgetIds(provider)
            if (ids.isNotEmpty()) {
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                context.sendBroadcast(intent)
            }
        }
    }
    private var renderedStyle: GlassAppearance? = null
    private var renderedBitmap: Bitmap? = null

    private fun material(style: GlassAppearance): Bitmap {
        renderedBitmap?.let { if (renderedStyle == style) return it }
        // Fixed small size keeps each RemoteViews bitmap under ~320 KiB.
        val bitmap = Bitmap.createBitmap(360, 216, Bitmap.Config.ARGB_8888)
        val glass = LiquidGlassDrawable(1.5f, style.accent("WA"), style, 24f)
        glass.setBounds(0, 0, bitmap.width, bitmap.height)
        glass.draw(Canvas(bitmap))
        renderedStyle = style
        renderedBitmap = bitmap
        return bitmap
    }

    fun base(context: Context, layout: Int): RemoteViews {
        val style = GlassAppearance.load(context.getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE), context)
        return RemoteViews(context.packageName, layout).apply {
            try {
                setImageViewBitmap(R.id.widget_bg, material(style))
            } catch (_: RuntimeException) {
                setImageViewResource(R.id.widget_bg, backgrounds[style.theme])
            }
            setTextColor(R.id.widget_caption, style.accent("WA"))
        }
    }
    fun openDashboard(context: Context): PendingIntent = PendingIntent.getActivity(context, 100,
        Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
class ClockGlassWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val rv = GlassWidgets.base(context, R.layout.widget_clock)
            rv.setOnClickPendingIntent(R.id.widget_root, GlassWidgets.openDashboard(context))
            manager.updateAppWidget(id, rv)
        }
    }
}
class DateGlassWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val rv = GlassWidgets.base(context, R.layout.widget_date)
            rv.setOnClickPendingIntent(R.id.widget_root, GlassWidgets.openDashboard(context))
            manager.updateAppWidget(id, rv)
        }
    }
}
class BatteryGlassWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        ids.forEach { id ->
            val rv = GlassWidgets.base(context, R.layout.widget_battery)
            rv.setTextViewText(R.id.widget_value, if (percent >= 0) "$percent%" else "—")
            rv.setTextViewText(R.id.widget_detail, if (charging) "Mengisi daya • sentuh refresh" else "Sentuh untuk refresh")
            rv.setProgressBar(R.id.widget_progress, 100, percent.coerceAtLeast(0), false)
            val refresh = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setClass(context, BatteryGlassWidget::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id))
            rv.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getBroadcast(context, id, refresh,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, rv)
        }
    }
}
