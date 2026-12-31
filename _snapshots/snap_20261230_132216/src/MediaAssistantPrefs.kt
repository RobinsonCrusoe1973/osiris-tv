package com.arczi.osiris

import android.content.Context
import java.util.Locale

object MediaAssistantPrefs {
    private const val PREFS_NAME = "osiris_media_ai_prefs"
    private const val KEY_TMDB_KEY = "tmdb_api_key"

    fun getTmdbApiKey(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TMDB_KEY, "")
            .orEmpty()
            .trim()
    }

    fun setTmdbApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TMDB_KEY, key.trim())
            .apply()
    }

    fun resolveTmdbLang(context: Context): String {
        val lang = context.resources.configuration.locales[0]?.language?.lowercase(Locale.ROOT) ?: "en"
        return when (lang) {
            "pl" -> "pl-PL"
            "de" -> "de-DE"
            "fr" -> "fr-FR"
            "es" -> "es-ES"
            "ja" -> "ja-JP"
            "ar" -> "ar-SA"
            else -> "en-US"
        }
    }
}