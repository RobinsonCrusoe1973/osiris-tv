package com.arczi.osiris

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class BackupManager(private val context: Context) {
    private val prefsNames = listOf(
        "osiris_bt_prefs",
        "osiris_auth_prefs",
        "osiris_epg_prefs",
        "osiris_favorites_prefs",
        "osiris_history_prefs",
        "osiris_home_widgets_prefs",
        "osiris_osd_prefs",
        "osiris_performance_prefs",
        "osiris_player_prefs",
        "osiris_prefs",
        "osiris_refresh_prefs",
        "osiris_resume_prefs"
    )

    fun backupFile(): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, "osiris_backup.json")
    }

    fun exportBackup(): File {
        val root = JSONObject()
        root.put("version", 1)
        root.put("app", "Osiris")
        root.put("timestamp", System.currentTimeMillis())
        val prefsObj = JSONObject()
        for (name in prefsNames) {
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val entriesObj = JSONObject()
            for ((k, v) in sp.all) {
                if (v == null) continue
                val entry = JSONObject()
                when (v) {
                    is Boolean -> { entry.put("t", "b"); entry.put("v", v) }
                    is Int -> { entry.put("t", "i"); entry.put("v", v) }
                    is Long -> { entry.put("t", "l"); entry.put("v", v) }
                    is Float -> { entry.put("t", "f"); entry.put("v", v.toDouble()) }
                    is String -> { entry.put("t", "s"); entry.put("v", v) }
                    is Set<*> -> {
                        val arr = JSONArray()
                        for (item in v) { if (item != null) arr.put(item.toString()) }
                        entry.put("t", "ss"); entry.put("v", arr)
                    }
                }
                if (entry.length() > 0) entriesObj.put(k, entry)
            }
            prefsObj.put(name, entriesObj)
        }
        root.put("prefs", prefsObj)
        val file = backupFile()
        file.parentFile?.mkdirs()
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }

    fun importBackup(): Pair<Boolean, String> {
        val file = backupFile()
        if (!file.exists()) return false to "Brak pliku: ${file.absolutePath}"
        val root = JSONObject(file.readText(Charsets.UTF_8))
        val prefsObj = root.optJSONObject("prefs") ?: return false to "Niepoprawny format JSON"
        var restoredFiles = 0
        for (name in prefsNames) {
            val entriesObj = prefsObj.optJSONObject(name) ?: continue
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            editor.clear()
            val keys = entriesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val entry = entriesObj.optJSONObject(k) ?: continue
                when (entry.optString("t")) {
                    "b" -> editor.putBoolean(k, entry.optBoolean("v", false))
                    "i" -> editor.putInt(k, entry.optInt("v", 0))
                    "l" -> editor.putLong(k, entry.optLong("v", 0L))
                    "f" -> editor.putFloat(k, entry.optDouble("v", 0.0).toFloat())
                    "s" -> editor.putString(k, entry.optString("v", ""))
                    "ss" -> {
                        val arr = entry.optJSONArray("v") ?: JSONArray()
                        val set = linkedSetOf<String>()
                        for (i in 0 until arr.length()) set.add(arr.optString(i))
                        editor.putStringSet(k, set)
                    }
                }
            }
            editor.apply()
            restoredFiles++
        }
        return true to "Przywrócono plików: $restoredFiles"
    }

    fun statsSummary(): String {
        val file = backupFile()
        if (!file.exists()) return "Brak pliku (${file.absolutePath})"
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val prefs = root.optJSONObject("prefs") ?: return "Niepoprawny JSON (brak prefs)"
            var nonEmpty = 0
            var totalKeys = 0
            val keys = prefs.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = prefs.optJSONObject(k) ?: continue
                val c = obj.length()
                if (c > 0) {
                    nonEmpty++
                    totalKeys += c
                }
            }
            val dt = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(file.lastModified()))
            "Plik: ${file.name} (${file.length()} B, $dt)\nSekcje z danymi: $nonEmpty / ${prefs.length()}, kluczy: $totalKeys"
        }.getOrElse { "Błąd odczytu JSON: ${it.message}" }
    }

    fun deleteBackup(): Boolean {
        val file = backupFile()
        return if (file.exists()) file.delete() else false
    }
}