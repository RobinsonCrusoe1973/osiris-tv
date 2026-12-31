package com.arczi.osiris

import android.content.Context

object StreamDiagnosticsFormatter {
    fun readFrozenAudioModeLabel(context: Context): String {
        val raw = context.applicationContext
            .getSharedPreferences("osiris_audio_prefs", Context.MODE_PRIVATE)
            .getString("audio_output_mode", "auto")
            ?.lowercase()
        return when (raw) {
            "passthrough" -> "PASSTHROUGH"
            "pcm" -> "PCM"
            else -> "AUTO"
        }
    }

    fun formatLine(
        width: Int,
        height: Int,
        fps: Float?,
        videoCodec: String?,
        audioCodec: String?,
        bufferMs: Long?,
        audioModeLabel: String
    ): String {
        val res = if (width > 0 && height > 0) "${width}x${height}" else "n/a"
        val fpsTxt = fps?.let { if (it > 0f) "${"%.1f".format(it)}fps" else null }
        val vCodec = videoCodec?.takeIf { it.isNotBlank() }
        val aCodec = audioCodec?.takeIf { it.isNotBlank() }
        val bufTxt = bufferMs?.let { "${it}ms" }

        return listOfNotNull(
            res,
            fpsTxt,
            vCodec,
            aCodec?.let { "A:$it" },
            "MODE:$audioModeLabel",
            bufTxt?.let { "BUF:$it" }
        ).joinToString(" | ")
    }
}
