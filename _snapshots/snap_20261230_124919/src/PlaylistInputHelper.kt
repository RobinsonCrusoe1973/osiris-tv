package com.arczi.osiris

import android.net.Uri

object PlaylistInputHelper {
    data class XtreamConfig(
        val host: String,
        val username: String,
        val password: String
    ) {
        fun buildM3uUrl(): String {
            val cleanHost = host.trim().trimEnd('/')
            val base = if (cleanHost.startsWith("http://") || cleanHost.startsWith("https://")) {
                cleanHost
            } else {
                "http://$cleanHost"
            }
            val u = Uri.encode(username.trim())
            val p = Uri.encode(password.trim())
            return "$base/get.php?username=$u&password=$p&type=m3u_plus&output=ts"
        }
    }

    fun normalizeM3uUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        val uri = Uri.parse(withScheme)
        val host = uri.host ?: return null
        return if (host.isNotBlank()) withScheme else null
    }

    fun parseXtream(host: String, username: String, password: String): XtreamConfig? {
        val h = host.trim()
        val u = username.trim()
        val p = password.trim()
        if (h.isEmpty() || u.isEmpty() || p.isEmpty()) return null
        return XtreamConfig(h, u, p)
    }
}
