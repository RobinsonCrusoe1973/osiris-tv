package com.arczi.osiris

import android.content.Context

object LicenseManager {
    private const val PREFS = "osiris_license_prefs"

    fun isLicensed(context: Context): Boolean = true
    fun isLicenseValid(context: Context): Boolean = true
    fun getLicenseKey(context: Context): String = "DEV_BYPASS"

    fun activateKey(context: Context, key: String = "DEV_BYPASS"): Boolean {
        return activateLicense(context, key)
    }

    fun activateLicense(context: Context, key: String): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("licensed", true)
            .putString("key", key.ifBlank { "DEV_BYPASS" })
            .apply()
        return true
    }

    fun clearLicense(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}