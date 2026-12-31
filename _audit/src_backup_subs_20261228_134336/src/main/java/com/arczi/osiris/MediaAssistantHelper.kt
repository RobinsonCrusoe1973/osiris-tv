package com.arczi.osiris

import java.util.Locale

enum class MediaQueryIntent {
    SUMMARY,
    SIMILAR,
    ACTOR,
    GENRE,
    REVIEW
}

data class MediaCatalogItem(
    val title: String,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val synopsis: String = "",
    val rating: Double? = null,
    val reviewNote: String = ""
)

data class MediaAssistantReply(
    val intent: MediaQueryIntent,
    val headline: String,
    val body: String,
    val suggestions: List<String> = emptyList()
)

object MediaAssistantHelper {

    fun detectIntent(question: String): MediaQueryIntent {
        val q = question.lowercase(Locale.ROOT)
        return when {
            listOf("recenz", "ocen", "warto", "review", "rating", "bewertung").any { q.contains(it) } -> MediaQueryIntent.REVIEW
            listOf("aktor", "obsad", "kto gra", "actor", "cast", "schauspieler").any { q.contains(it) } -> MediaQueryIntent.ACTOR
            listOf("podobn", "jak ten", "similar", "ähnlich", "parecid").any { q.contains(it) } -> MediaQueryIntent.SIMILAR
            listOf("przygod", "komed", "akcj", "thriller", "sci-fi", "horror", "gatunek", "genre", "adventure").any { q.contains(it) } -> MediaQueryIntent.GENRE
            else -> MediaQueryIntent.SUMMARY
        }
    }

    fun answer(
        question: String,
        currentTitle: String,
        catalog: List<MediaCatalogItem>
    ): MediaAssistantReply {
        val intent = detectIntent(question)
        val current = catalog.firstOrNull { it.title.equals(currentTitle, ignoreCase = true) }

        return when (intent) {
            MediaQueryIntent.SUMMARY -> {
                val text = current?.synopsis?.takeIf { it.isNotBlank() }
                    ?: "Brak lokalnego opisu dla \"$currentTitle\". Podłącz źródło metadanych lub API, aby pobrać streszczenie."
                MediaAssistantReply(intent, "Streszczenie: $currentTitle", text)
            }

            MediaQueryIntent.SIMILAR -> {
                val baseGenres = current?.genres?.map { it.lowercase(Locale.ROOT) }.orEmpty()
                val matches = catalog
                    .filterNot { it.title.equals(currentTitle, ignoreCase = true) }
                    .filter { item -> baseGenres.isNotEmpty() && item.genres.any { it.lowercase(Locale.ROOT) in baseGenres } }
                    .take(5)
                val titles = matches.map { item ->
                    item.year?.let { "${item.title} ($it)" } ?: item.title
                }
                val body = if (titles.isNotEmpty()) "Podobne tytuły w katalogu: ${titles.joinToString(", ")}."
                else "Nie mam jeszcze w katalogu podobnych tytułów do \"$currentTitle\"."
                MediaAssistantReply(intent, "Podobne do: $currentTitle", body, titles)
            }

            MediaQueryIntent.ACTOR -> {
                val q = question.lowercase(Locale.ROOT)
                val targetActor = current?.actors?.firstOrNull { q.contains(it.lowercase(Locale.ROOT)) }
                val list = if (targetActor != null) {
                    catalog.filter { item -> item.actors.any { it.equals(targetActor, ignoreCase = true) } }.map { it.title }
                } else {
                    current?.actors.orEmpty()
                }
                val headline = if (targetActor != null) "Tytuły z aktorem: $targetActor" else "Obsada: $currentTitle"
                val body = if (list.isNotEmpty()) list.joinToString(", ")
                else "Brak danych o obsadzie dla \"$currentTitle\" w lokalnym katalogu."
                MediaAssistantReply(intent, headline, body, list)
            }

            MediaQueryIntent.GENRE -> {
                val q = question.lowercase(Locale.ROOT)
                val requestedGenre = listOf(
                    "przygod" to "adventure",
                    "akcj" to "action",
                    "komed" to "comedy",
                    "thriller" to "thriller",
                    "sci-fi" to "sci-fi",
                    "horror" to "horror"
                ).firstOrNull { q.contains(it.first) }?.second ?: "adventure"

                val matches = catalog.filter { item ->
                    item.genres.any { g ->
                        val gl = g.lowercase(Locale.ROOT)
                        gl.contains(requestedGenre) || gl.contains(requestedGenre.take(5))
                    }
                }.map { it.title }
                val body = if (matches.isNotEmpty()) matches.joinToString(", ")
                else "Brak pozycji dla gatunku \"$requestedGenre\" w katalogu."
                MediaAssistantReply(intent, "Kategoria: $requestedGenre", body, matches)
            }

            MediaQueryIntent.REVIEW -> {
                val ratingStr = current?.rating?.let { String.format(Locale.US, "%.1f/10", it) } ?: "brak oceny"
                val note = current?.reviewNote?.takeIf { it.isNotBlank() }
                    ?: "Brak lokalnej recenzji dla \"$currentTitle\"."
                MediaAssistantReply(intent, "Recenzja: $currentTitle ($ratingStr)", note)
            }
        }
    }
}