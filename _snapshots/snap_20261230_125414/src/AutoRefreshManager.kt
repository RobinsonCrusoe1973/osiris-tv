package com.arczi.osiris
import android.content.Context
class AutoRefreshManager(context: Context) {
    private val prefs = context.getSharedPreferences("osiris_refresh_prefs", Context.MODE_PRIVATE)
    val intervalHoursPresets: List<Int> = listOf(0, 1, 2, 4, 6, 12, 24)
    fun getIntervalHours(): Int = prefs.getInt("refresh_interval_hours", 2)
    fun setIntervalHours(hours: Int) = prefs.edit().putInt("refresh_interval_hours", hours).apply()
}
