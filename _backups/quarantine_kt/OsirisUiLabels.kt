package com.arczi.osiris

object OsirisUiLabels {
    val navLabels = listOf(
        "Home",
        "Live TV",
        "Filmy",
        "Seriale",
        "Biblioteka",
        "Ustawienia"
    )

    val actionLabels = listOf(
        "Odtwórz",
        "Szukaj filmów",
        "Odśwież wszystko",
        "Moja lista",
        "Przypomnienie"
    )

    fun formatNowLine(title: String): String =
        "TERAZ: ${title.ifBlank { "Brak danych" }.trim()}"

    fun formatNextLine(timeRange: String, title: String): String =
        "NASTĘPNIE: ${timeRange.trim()} ${title.trim()}".trim()

    fun formatLaterLine(timeRange: String, title: String): String =
        "POTEM: ${timeRange.trim()} ${title.trim()}".trim()

    fun remainingMinutesText(endEpochSec: Long, nowEpochSec: Long): String {
        val leftMin = ((endEpochSec - nowEpochSec) / 60L).coerceAtLeast(0L)
        return "$leftMin min left"
    }
}