package com.arczi.osiris

class QrLoginHelper {
    fun buildPairingPayload(code: String): String {
        return "osiris://pair?code=$code"
    }

    fun parseCredentials(raw: String): Triple<String, String, String>? {
        val parts = raw.trim().split("|")
        if (parts.size != 3) return null
        val server = parts[0].trim().trimEnd('/')
        val user = parts[1].trim()
        val pass = parts[2].trim()
        if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) return null
        return Triple(server, user, pass)
    }
}