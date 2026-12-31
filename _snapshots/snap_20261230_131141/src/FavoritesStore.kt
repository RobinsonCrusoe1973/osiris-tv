package com.arczi.osiris

import android.content.Context
import org.json.JSONObject
import java.net.URI
import java.util.Locale

object FavoritesStore {
    private const val PREFS_NAME = "osiris_favorites_prefs"
    private const val KEY_SET = "favorites_json"

    data class FavoriteItem(
        val channelKey: String,
        val id: String,
        val title: String,
        val url: String,
        val type: String,
        val rawJson: String
    )

    fun buildChannelKey(
        id: String?,
        title: String?,
        url: String?,
        type: String? = "live"
    ): String {
        val normType = (type ?: "live").trim().lowercase(Locale.ROOT).ifEmpty { "live" }
        val cleanId = (id ?: "").trim()
        if (cleanId.isNotEmpty() && !cleanId.equals(title ?: "", ignoreCase = true)) {
            return "$normType:id:${cleanId.lowercase(Locale.ROOT)}"
        }
        val cleanUrl = normalizeUrl(url)
        if (cleanUrl.isNotEmpty()) {
            return "$normType:url:$cleanUrl"
        }
        val cleanTitle = normalizeTitle(title)
        return "$normType:title:$cleanTitle"
    }

    fun removeKeys(context: Context, keys: Collection<String>): Int {
        if (keys.isEmpty()) return 0
        val targetKeys = keys.toSet()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = (prefs.getStringSet(KEY_SET, emptySet()) ?: emptySet()).toMutableSet()
        val toRemove = current.filter { raw ->
            val item = parseEntry(raw) ?: return@filter false
            targetKeys.contains(item.channelKey) ||
            (item.url.isNotBlank() && targetKeys.contains(normalizeUrl(item.url)))
        }
        if (toRemove.isEmpty()) return 0
        current.removeAll(toRemove.toSet())
        prefs.edit().putStringSet(KEY_SET, current).apply()
        return toRemove.size
    }
    fun loadAll(context: Context): List<FavoriteItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawSet = prefs.getStringSet(KEY_SET, emptySet()) ?: emptySet()
        val byKey = LinkedHashMap<String, FavoriteItem>()
        for (raw in rawSet) {
            val item = parseEntry(raw) ?: continue
            if (!byKey.containsKey(item.channelKey)) {
                byKey[item.channelKey] = item
            }
        }
        return byKey.values.toList()
    }

    fun isFavorite(context: Context, id: String?, title: String?, url: String?, type: String? = "live"): Boolean {
        val key = buildChannelKey(id, title, url, type)
        return loadAll(context).any { it.channelKey == key }
    }

    fun toggle(
        context: Context,
        id: String,
        title: String,
        url: String,
        type: String = "live"
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = (prefs.getStringSet(KEY_SET, emptySet()) ?: emptySet()).toMutableSet()
        val targetKey = buildChannelKey(id, title, url, type)

        val matchingRaw = current.filter { raw ->
            val parsed = parseEntry(raw)
            parsed?.channelKey == targetKey
        }

        val removed = matchingRaw.isNotEmpty()
        if (removed) {
            current.removeAll(matchingRaw.toSet())
        } else {
            val obj = JSONObject().apply {
                put("channel_key", targetKey)
                put("id", id)
                put("stream_id", id)
                put("title", title)
                put("name", title)
                put("url", url)
                put("stream_url", url)
                put("type", type)
                put("stream_type", type)
                put("is_vod", type.equals("vod", ignoreCase = true) || type.equals("series", ignoreCase = true))
            }
            current.add(obj.toString())
        }

        prefs.edit().putStringSet(KEY_SET, HashSet(current)).apply()
        return !removed
    }

    private fun parseEntry(raw: String): FavoriteItem? {
        return runCatching {
            val o = JSONObject(raw)
            val id = o.optString("stream_id", o.optString("id", "")).trim()
            val title = o.optString("name", o.optString("title", "")).trim()
            val url = o.optString("stream_url", o.optString("url", "")).trim()
            val type = o.optString("stream_type", o.optString("type", "live")).trim().ifEmpty { "live" }
            val explicitKey = o.optString("channel_key", "").trim()
            val key = if (explicitKey.isNotEmpty()) explicitKey else buildChannelKey(id, title, url, type)
            FavoriteItem(key, id, title, url, type, raw)
        }.getOrNull()
    }

    private fun normalizeUrl(raw: String?): String {
        val s = (raw ?: "").trim()
        if (s.isEmpty()) return ""
        return runCatching {
            val uri = URI(s)
            val host = (uri.host ?: "").lowercase(Locale.ROOT)
            val path = (uri.rawPath ?: "").trimEnd('/')
            if (host.isNotEmpty() || path.isNotEmpty()) "$host$path" else s.substringBefore('?').lowercase(Locale.ROOT)
        }.getOrDefault(s.substringBefore('?').lowercase(Locale.ROOT))
    }

    private fun normalizeTitle(raw: String?): String =
        (raw ?: "").trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
}
