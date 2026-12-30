package com.prstn.dynamicbar

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.text.DateFormat
import java.util.Date

object NotificationOptions {
    const val KEY_HISTORY = "notification_history_ram_v3"
    const val KEY_PRIORITY = "priority_apps_v3"
    const val KEY_AVATAR = "contact_avatar_v3"
    const val KEY_DOUBLE_TAP = "double_tap_action_v3"
    const val KEY_LONG_PRESS = "long_press_action_v3"
    val actions = listOf("Buka pesan","Buka aplikasi","Perluas antrean","Tutup bar")
    fun prioritized(p: SharedPreferences) = p.getStringSet(KEY_PRIORITY,emptySet())?.toSet().orEmpty()

    data class Entry(val key: String,val app: String,val sender: String,val message: String,val at: Long)
    private val items=ArrayDeque<Entry>()
    @Synchronized fun add(p: SharedPreferences,item: InboxItem) {
        if(!p.getBoolean(KEY_HISTORY,false)) return
        val show=p.getBoolean(DynamicBarOverlay.KEY_MESSAGE,true)
        val row=Entry(item.key,item.source.name,if(show)item.sender.take(80) else "Notifikasi baru",
            if(show)item.message.take(240) else "Isi disembunyikan",System.currentTimeMillis())
        val matching=items.indexOfFirst { it.key==row.key }
        if(matching>=0) items.removeAt(matching)
        items.addFirst(row)
        while(items.size>20)items.removeLast()
    }
    @Synchronized fun history(): List<String> = items.map {
        "${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.at))} • ${it.app}\n${it.sender}\n${it.message}"
    }
    @Synchronized fun clearHistory() { items.clear() }
    fun thumbnail(c:Context, drawable:Drawable?): Drawable? {
        drawable ?: return null
        return try {
            val size=(48*c.resources.displayMetrics.density).toInt().coerceIn(48,144)
            val bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
            val copied=drawable.constantState?.newDrawable()?.mutate() ?: drawable
            copied.setBounds(0,0,size,size);copied.draw(Canvas(bitmap))
            BitmapDrawable(c.resources,bitmap)
        } catch (_:RuntimeException) { null } catch (_:OutOfMemoryError) { null }
    }
}
