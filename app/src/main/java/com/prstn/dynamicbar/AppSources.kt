package com.prstn.dynamicbar

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences

data class SourceApp(val pkg: String, val name: String, val short: String)

object AppSources {
    const val KEY_APPS = "selected_notification_apps"
    private val known = listOf(
        SourceApp("com.whatsapp", "WhatsApp", "WA"),
        SourceApp("com.whatsapp.w4b", "WhatsApp Business", "WA"),
        SourceApp("com.instagram.android", "Instagram", "IG"),
        SourceApp("org.telegram.messenger", "Telegram", "TG"),
        SourceApp("org.thunderdog.challegram", "Telegram X", "TG"),
        SourceApp("com.facebook.orca", "Messenger", "MS"),
        SourceApp("com.google.android.gm", "Gmail", "GM"),
        SourceApp("com.google.android.apps.messaging", "Messages", "SMS"),
        SourceApp("com.android.mms", "SMS", "SMS"),
        SourceApp("com.discord", "Discord", "DC"),
        SourceApp("com.zhiliaoapp.musically", "TikTok", "TT")
    )
    fun selected(prefs: SharedPreferences): Set<String> {
        if (prefs.contains(KEY_APPS)) return prefs.getStringSet(KEY_APPS, emptySet())?.toSet() ?: emptySet()
        return buildSet {
            if (prefs.getBoolean(DynamicBarOverlay.KEY_WA, true)) {
                add("com.whatsapp"); add("com.whatsapp.w4b")
            }
            if (prefs.getBoolean(DynamicBarOverlay.KEY_IG, true)) add("com.instagram.android")
        }
    }
    fun info(context: Context, pkg: String): SourceApp =
        known.firstOrNull { it.pkg == pkg } ?: run {
            val name = try {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) { pkg.substringAfterLast('.') }
            SourceApp(pkg, name, name.take(2).uppercase())
        }
    fun catalog(context: Context): List<SourceApp> {
        val result = linkedMapOf<String, SourceApp>()
        known.forEach { result[it.pkg] = it }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0).forEach { resolve ->
            val pkg = resolve.activityInfo.packageName
            if (pkg != context.packageName && !result.containsKey(pkg)) {
                val name = resolve.loadLabel(pm).toString()
                result[pkg] = SourceApp(pkg, name, name.take(2).uppercase())
            }
        }
        val prefs = context.getSharedPreferences(DynamicBarOverlay.PREFS_NAME, Context.MODE_PRIVATE)
        selected(prefs).forEach { if (!result.containsKey(it)) result[it] = info(context, it) }
        return result.values.sortedBy { it.name.lowercase() }
    }
}
