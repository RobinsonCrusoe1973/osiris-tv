package com.arczi.osiris

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future

object OsirisShortEpg {
    data class Entry(val nowTitle: String, val nextTitle: String, val fetchedAtMs: Long, val stopEpochMs: Long = 0L)

    private val executor = Executors.newFixedThreadPool(3)
    private val cache = ConcurrentHashMap<String, Entry>()
    private val inflightMap = ConcurrentHashMap<String, Future<*>>()
    private const val TTL_MS = 12 * 60 * 1000L
    private const val EMPTY_TTL_MS = 45 * 1000L

    private fun decodeField(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val bytes = Base64.decode(trimmed, Base64.DEFAULT)
            val txt = String(bytes, Charsets.UTF_8)
            if (txt.all { it.code >= 32 || it == '\n' || it == '\r' || it == '\t' }) txt.trim() else trimmed
        } catch (_: Exception) {
            trimmed
        }
    }

    fun fetchAsync(
        server: String,
        user: String,
        pass: String,
        streamId: String,
        onResult: (nowTitle: String, nextTitle: String) -> Unit
    ) {
        val base = server.trim().trimEnd('/')
        if (base.isEmpty() || user.isEmpty() || pass.isEmpty() || streamId.isEmpty()) return

        val key = "$base|$streamId"
        val now = System.currentTimeMillis()
        cache[key]?.let { cached ->
            if (now - cached.fetchedAtMs < TTL_MS) {
                onResult(cached.nowTitle, cached.nextTitle)
                return
            }
        }
        if (inflightMap.containsKey(key)) return
        val fut = executor.submit {
            try {
                val urlStr = "$base/player_api.php?username=$user&password=$pass&action=get_short_epg&stream_id=$streamId&limit=2"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 5000
                    requestMethod = "GET"
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()

                val arr = JSONObject(body).optJSONArray("epg_listings")
                val nowTitle = if (arr != null && arr.length() > 0) decodeField(arr.getJSONObject(0).optString("title", "")) else ""
                val nextTitle = if (arr != null && arr.length() > 1) decodeField(arr.getJSONObject(1).optString("title", "")) else ""

                val fetchedAt = System.currentTimeMillis(); val effectiveFetchedAt = if (nowTitle.isBlank() && nextTitle.isBlank()) fetchedAt - (TTL_MS - EMPTY_TTL_MS) else fetchedAt; cache[key] = Entry(nowTitle, nextTitle, effectiveFetchedAt)
                onResult(nowTitle, nextTitle)
        } catch (_: Exception) {
        } finally {
            inflightMap.remove(key)
        }
        }
        if (inflightMap.putIfAbsent(key, fut) != null) fut.cancel(false)
    }
    private fun parseStopEpochMs(obj: JSONObject): Long {
        val keys = listOf("stop_timestamp", "end_timestamp", "stop", "end", "t_stop")
        for (k in keys) {
            val raw = obj.opt(k)?.toString()?.trim().orEmpty()
            if (raw.isEmpty()) continue
            raw.toLongOrNull()?.let { num ->
                if (num > 0L) return if (num < 10_000_000_000L) num * 1000L else num
            }
            for (fmt in listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm")) {
                try {
                    val sdf = java.text.SimpleDateFormat(fmt, java.util.Locale.US)
                    val dt = sdf.parse(raw)
                    if (dt != null && dt.time > 0L) return dt.time
                } catch (_: Exception) {
                }
            }
        }
        return 0L
    }

    fun fetchAsyncWithMeta(
        server: String,
        user: String,
        pass: String,
        streamId: String,
        onResult: (nowTitle: String, nextTitle: String, stopEpochMs: Long) -> Unit
    ) {
        val base = server.trim().trimEnd('/')
        if (base.isEmpty() || user.isEmpty() || pass.isEmpty() || streamId.isEmpty()) return

        val key = "$base|$streamId"
        val now = System.currentTimeMillis()
        cache[key]?.let { cached ->
            if (now - cached.fetchedAtMs < TTL_MS) {
                onResult(cached.nowTitle, cached.nextTitle, cached.stopEpochMs)
                return
            }
        }

        if (inflightMap.containsKey(key)) return
        val fut = executor.submit {
            try {
                val urlStr = "$base/player_api.php?username=$user&password=$pass&action=get_short_epg&stream_id=$streamId&limit=2"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 5000
                    requestMethod = "GET"
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val arr = JSONObject(body).optJSONArray("epg_listings")
                val firstObj = if (arr != null && arr.length() > 0) arr.optJSONObject(0) else null
                val nowTitle = if (firstObj != null) decodeField(repairMojibake(firstObj.optString("title", ""))) else ""
                val nextTitle = if (arr != null && arr.length() > 1) decodeField(arr.optJSONObject(1).optString("title", "")) else ""
                val stopMs = if (firstObj != null) parseStopEpochMs(firstObj) else 0L

                val fetchedAt = System.currentTimeMillis()
                val effectiveFetchedAt = if (nowTitle.isBlank() && nextTitle.isBlank()) fetchedAt - (TTL_MS - EMPTY_TTL_MS) else fetchedAt
                cache[key] = Entry(nowTitle, nextTitle, effectiveFetchedAt, stopMs)
                onResult(nowTitle, nextTitle, stopMs)
            } catch (_: Exception) {
            } finally {
                inflightMap.remove(key)
            }
        }
        inflightMap[key] = fut
    }
}

fun osirisBindOverlayEpg(
    root: android.view.View,
    channelName: String,
    categoryName: String?,
    entries: List<OsirisEpgEntry>,
    nowMs: Long = System.currentTimeMillis()
) {
    OsirisEpgOverlayBinder.bind(root, channelName, categoryName, entries, nowMs)
}
private fun repairMojibake(input: String): String {
    if (input.isEmpty()) return input
    val markers = listOf("\u00C3", "\u00C4", "\u00C5", "\u00C2", "\u00E2\u0080", "\u00EF\u00BF\u00BD")
    if (markers.none { input.contains(it) }) return input
    return try {
        val bytes = input.toByteArray(Charsets.ISO_8859_1)
        val decoded = String(bytes, Charsets.UTF_8)
        if (decoded.contains('\uFFFD')) input else decoded
    } catch (_: Exception) {
        input
    }
}