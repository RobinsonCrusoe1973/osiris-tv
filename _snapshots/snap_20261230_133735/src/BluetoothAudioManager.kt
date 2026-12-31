package com.arczi.osiris

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings

class BluetoothAudioManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("osiris_bt_prefs", Context.MODE_PRIVATE)
    fun isAutoSyncEnabled(): Boolean = prefs.getBoolean("bt_auto_sync", true)
    fun setAutoSyncEnabled(enabled: Boolean) = prefs.edit().putBoolean("bt_auto_sync", enabled).apply()
    fun getBluetoothDelayMs(): Int = prefs.getInt("bt_delay_ms", 200)
    fun setBluetoothDelayMs(delayMs: Int) = prefs.edit().putInt("bt_delay_ms", delayMs.coerceIn(0, 1000)).apply()
    fun getConnectedDeviceName(): String? = try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val bt = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        if (bt != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) bt.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Urządzenie Bluetooth"
        else if (bt != null) "Urządzenie Bluetooth" else null
    } catch (_: Exception) { null }
    fun openSystemBluetoothSettings() {
        try { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { android.util.Log.w("OsirisCatch", "BluetoothAudioManager.kt#1") }
    }
}
