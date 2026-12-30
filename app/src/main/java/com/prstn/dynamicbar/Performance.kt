package com.prstn.dynamicbar

import android.content.Context
import android.content.SharedPreferences
import android.os.PowerManager

object Performance {
    const val KEY_ECO = "power_eco_v3"
    const val KEY_GAME = "manual_game_mode_v3"
    const val KEY_WIDTH = "bar_width_pct_v3"
    const val KEY_HEIGHT = "bar_min_height_dp_v3"
    const val KEY_RADIUS = "bar_radius_dp_v3"
    const val KEY_TEXT = "bar_text_percent_v3"
    const val KEY_ICON = "bar_icon_dp_v3"
    const val DEFAULT_WIDTH = 94
    const val DEFAULT_HEIGHT = 64
    const val DEFAULT_RADIUS = 28
    const val DEFAULT_TEXT = 100
    const val DEFAULT_ICON = 38

    fun eco(prefs: SharedPreferences, context: Context? = null) =
        prefs.getBoolean(KEY_ECO, true) ||
            context?.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    fun width(prefs: SharedPreferences) = prefs.getInt(KEY_WIDTH,DEFAULT_WIDTH).coerceIn(55,96)
    fun height(prefs: SharedPreferences) = prefs.getInt(KEY_HEIGHT,DEFAULT_HEIGHT).coerceIn(48,110)
    fun radius(prefs: SharedPreferences) = prefs.getInt(KEY_RADIUS,DEFAULT_RADIUS).coerceIn(8,40)
    fun textScale(prefs: SharedPreferences) = prefs.getInt(KEY_TEXT,DEFAULT_TEXT).coerceIn(85,120)/100f
    fun icon(prefs: SharedPreferences) = prefs.getInt(KEY_ICON,DEFAULT_ICON).coerceIn(24,48)
}
