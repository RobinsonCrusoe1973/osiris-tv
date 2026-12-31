package com.arczi.osiris

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object ConfigBackupManager {
    // Celowo pomijamy osiris_audio_prefs przy imporcie, dopoki tor audio jest zamrozony.
    private val prefsList = listOf(
        "osiris_auth_prefs",
        "osiris_player_prefs",
        "osiris_resume_prefs",
        "osiris_history_prefs",
        "osiris_favorites_prefs",
        "osiris_osd_prefs",
        "osiris_epg_prefs",
        "osiris_groups_prefs",
        "osiris_refresh_prefs",
        "osiris_settings_prefs",
        "osiris_reminder_prefs"
    )

    fun exportJson(context: Context): String {
        val appCtx = context.applicationContext
        val rootObj = JSONObject()
        rootObj.put("schema", 2)
        rootObj.put("package", appCtx.packageName)
        rootObj.put("exportedAtMs", System.currentTimeMillis())

        val prefsObj = JSONObject()
        for (name in prefsList) {
            val sp = appCtx.getSharedPreferences(name, Context.MODE_PRIVATE)
            val entry = JSONObject()
            for ((k, v) in sp.all) {
                when (v) {
                    null -> Unit
                    is Set<*> -> {
                        val arr = JSONArray()
                        v.forEach { item -> if (item != null) arr.put(item.toString()) }
                        entry.put(k, arr)
                    }
                    else -> entry.put(k, v)
                }
            }
            prefsObj.put(name, entry)
        }
        rootObj.put("prefs", prefsObj)
        return rootObj.toString(2)
    }

    fun writeBackupFile(context: Context, outFile: File): Boolean {
        return try {
            outFile.parentFile?.mkdirs()
            outFile.writeText(exportJson(context), Charsets.UTF_8)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun importJson(context: Context, rawJson: String): Int {
        val appCtx = context.applicationContext
        val rootObj = JSONObject(rawJson)
        val prefsObj = rootObj.optJSONObject("prefs") ?: return 0
        var restored = 0
        val keys = prefsObj.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            if (name == "osiris_audio_prefs" || name !in prefsList) continue
            val entry = prefsObj.optJSONObject(name) ?: continue
            val editor = appCtx.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            editor.clear()
            val eKeys = entry.keys()
            while (eKeys.hasNext()) {
                val k = eKeys.next()
                val v = entry.opt(k)
                when (v) {
                    is Boolean -> editor.putBoolean(k, v)
                    is Int -> editor.putInt(k, v)
                    is Long -> editor.putLong(k, v)
                    is Double -> editor.putFloat(k, v.toFloat())
                    is Float -> editor.putFloat(k, v)
                    is String -> editor.putString(k, v)
                    is JSONArray -> {
                        val set = LinkedHashSet<String>(v.length())
                        for (i in 0 until v.length()) {
                            val item = v.opt(i)
                            if (item != null) set.add(item.toString())
                        }
                        editor.putStringSet(k, set)
                    }
                }
            }
            editor.apply()
            restored++
        }
        return restored
    }
    fun exportSnapshotFor(context: Context, backupFile: File): File {
        val out = File(backupFile.parentFile, "osiris_config_v2.json")
        writeBackupFile(context, out)
        return out
    }
}
