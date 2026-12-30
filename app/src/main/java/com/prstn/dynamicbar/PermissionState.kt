package com.prstn.dynamicbar

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

object PermissionState {
    fun component(context: Context) = ComponentName(context, DynamicBarService::class.java)

    fun listenerGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            context.getSystemService(NotificationManager::class.java)
                ?.isNotificationListenerAccessGranted(component(context)) == true
        } else {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }
    }

    fun reconnect(context: Context): Boolean {
        if (!listenerGranted(context)) return false
        return try {
            NotificationListenerService.requestRebind(component(context))
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}

object BarState {
    // RAM-only diagnostics. Never store or log senders or message content.
    @Volatile var connected = false
    @Volatile var lastOverlay = "Belum diuji"
}
