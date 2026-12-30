package com.prstn.dynamicbar

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONObject
import org.json.JSONArray

/** Export chosen appearance/behavior settings only; never notification bodies, secrets or file paths. */
object SettingsBackup {
    private val switches = setOf(
        DynamicBarOverlay.KEY_ENABLED,DynamicBarOverlay.KEY_CAMERA,DynamicBarOverlay.KEY_QUEUE,DynamicBarOverlay.KEY_GESTURES,
        DynamicBarOverlay.KEY_HAPTIC,DynamicBarOverlay.KEY_WA,DynamicBarOverlay.KEY_IG,DynamicBarOverlay.KEY_MESSAGE,
        DynamicBarOverlay.KEY_SPRING,Performance.KEY_ECO,Performance.KEY_GAME,NotificationOptions.KEY_HISTORY,NotificationOptions.KEY_AVATAR,GlassAppearance.KEY_WALLPAPER,LiveActivities.KEY_POWER,Updater.KEY_AUTO
    )
    private val ints = mapOf(
        DynamicBarOverlay.KEY_OFFSET_Y to (0..96),DynamicBarOverlay.KEY_OFFSET_X to (-60..60),
        DynamicBarOverlay.KEY_DURATION to (2..10),DynamicBarOverlay.KEY_ANIMATION to (0..4),
        DynamicBarOverlay.KEY_ANIMATION_SPEED to (180..650), GlassAppearance.KEY_THEME to (0..7),
        GlassAppearance.KEY_OPACITY to (70..100),GlassAppearance.KEY_SHINE to (0..100),
        GlassAppearance.KEY_COLOR to (0..0xFFFFFF),GlassAppearance.KEY_QUALITY to (0..2),
        Performance.KEY_WIDTH to (55..96),Performance.KEY_HEIGHT to (48..110),Performance.KEY_RADIUS to (8..40),
        Performance.KEY_ICON to (24..48),Performance.KEY_TEXT to (85..120),
        NotificationOptions.KEY_DOUBLE_TAP to (0..3),NotificationOptions.KEY_LONG_PRESS to (0..3)
    )
    private val clockSwitches=setOf(ClockSettings.SHOW_DATE,ClockSettings.TWELVE_HOUR,ClockSettings.DEPTH,ClockSettings.SMART_DEPTH)
    private val clockInts=mapOf(ClockSettings.FONT to (0..5),ClockSettings.STYLE to (0..3),
        ClockSettings.COLOR to (Int.MIN_VALUE..Int.MAX_VALUE),ClockSettings.X to (10..90),ClockSettings.Y to (10..82),
        ClockSettings.SIZE to (12..40),ClockSettings.OPACITY to (25..100),ClockSettings.DARKEN to (0..60))
    fun write(c: Context, uri: Uri) {
        val p=c.getSharedPreferences(DynamicBarOverlay.PREFS_NAME,Context.MODE_PRIVATE)
        val clock=ClockSettings.prefs(c)
        val bar=JSONObject()
        for(k in switches) if(p.contains(k)) bar.put(k,p.getBoolean(k,false))
        for(k in ints.keys) if(p.contains(k)) bar.put(k,p.getInt(k,0))
        bar.put(AppSources.KEY_APPS,JSONArray(AppSources.selected(p).sorted()))
        bar.put(Updater.KEY_CHANNEL,Updater.channel(c))
        bar.put(NotificationOptions.KEY_PRIORITY,JSONArray(NotificationOptions.prioritized(p).sorted()))
        val cw=JSONObject()
        for(k in clockSwitches) if(clock.contains(k)) cw.put(k,clock.getBoolean(k,false))
        for(k in clockInts.keys) if(clock.contains(k)) cw.put(k,clock.getInt(k,0))
        val data=JSONObject().put("format","p65-settings-v1").put("bar",bar).put("clock",cw).toString(2)
        c.contentResolver.openOutputStream(uri,"wt")?.use { it.write(data.toByteArray(Charsets.UTF_8)) }
            ?: error("Tidak dapat membuka file.")
    }
    private fun apply(obj: JSONObject, p: SharedPreferences.Editor, bools: Set<String>, numbers: Map<String,IntRange>) {
        for(k in bools) if(obj.has(k)) { val value=obj.opt(k);if(value is Boolean)p.putBoolean(k,value) }
        for((k,range) in numbers) if(obj.has(k)) {
            val v=obj.opt(k)
            if(v is Number && v.toLong() in range.first.toLong()..range.last.toLong()) p.putInt(k,v.toInt())
        }
    }
    fun read(c: Context, uri: Uri) {
        val content=c.contentResolver.openInputStream(uri)?.use { input ->
            val output=java.io.ByteArrayOutputStream();val buf=ByteArray(4096)
            while(true) { val n=input.read(buf);if(n<0)break; require(output.size()+n<=65536){"File terlalu besar."};output.write(buf,0,n) }
            output.toString("UTF-8")
        } ?: error("Tidak dapat membuka file.")
        val root=JSONObject(content)
        require(root.optString("format")=="p65-settings-v1") { "Format backup tidak dikenali." }
        val bar=root.getJSONObject("bar");val clock=root.getJSONObject("clock")
        val e=c.getSharedPreferences(DynamicBarOverlay.PREFS_NAME,Context.MODE_PRIVATE).edit()
        val ce=ClockSettings.prefs(c).edit()
        apply(bar,e,switches,ints);apply(clock,ce,clockSwitches,clockInts)
        bar.optJSONArray(AppSources.KEY_APPS)?.let { list ->
            val appSet=mutableSetOf<String>()
            for(i in 0 until minOf(200,list.length())) {
                val pkg=list.optString(i)
                if(pkg.length in 1..160 && pkg.matches(Regex("[A-Za-z0-9_.]+"))) appSet.add(pkg)
            }
            e.putStringSet(AppSources.KEY_APPS,appSet)
        }
        bar.optJSONArray(NotificationOptions.KEY_PRIORITY)?.let { list ->
            val packages=mutableSetOf<String>()
            for(i in 0 until minOf(200,list.length())) {
                val pkg=list.optString(i); if(pkg.length in 1..160 && pkg.matches(Regex("[A-Za-z0-9_.]+"))) packages.add(pkg)
            }
            e.putStringSet(NotificationOptions.KEY_PRIORITY,packages)
        }
        val channel=bar.optString(Updater.KEY_CHANNEL)
        if(channel in listOf("beta","stable")) e.putString(Updater.KEY_CHANNEL,channel)
        e.apply();ce.apply();NotificationOptions.clearHistory()
    }
}
