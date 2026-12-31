package com.arczi.osiris

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object TmdbAssistantClient {

    private const val BASE = "https://api.themoviedb.org/3"

    fun fetchEnrichedCatalog(
        apiKey: String,
        currentTitle: String,
        langCode: String = "pl-PL"
    ): List<MediaCatalogItem> {
        if (apiKey.isBlank() || currentTitle.isBlank()) return emptyList()
        return runCatching {
            val encoded = URLEncoder.encode(currentTitle.trim(), "UTF-8")
            val searchJson = getJson("$BASE/search/multi?api_key=$apiKey&language=$langCode&query=$encoded")
                ?: return emptyList()
            val results = searchJson.optJSONArray("results") ?: return emptyList()
            if (results.length() == 0) return emptyList()

            val first = results.getJSONObject(0)
            val mediaType = first.optString("media_type", "movie").let {
                if (it == "tv" || it == "movie") it else "movie"
            }
            val id = first.optInt("id", -1)
            if (id <= 0) return emptyList()

            val detail = getJson("$BASE/$mediaType/$id?api_key=$apiKey&language=$langCode&append_to_response=credits,similar")
                ?: return emptyList()

            val title = detail.optString("title").ifBlank { detail.optString("name") }.ifBlank { currentTitle }
            val release = detail.optString("release_date").ifBlank { detail.optString("first_air_date") }
            val year = release.take(4).toIntOrNull()
            val synopsis = detail.optString("overview", "")
            val rating = detail.optDouble("vote_average", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }

            val genres = buildList {
                detail.optJSONArray("genres")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val g = arr.optJSONObject(i)?.optString("name").orEmpty()
                        if (g.isNotBlank()) add(g)
                    }
                }
            }

            val actors = buildList {
                detail.optJSONObject("credits")?.optJSONArray("cast")?.let { arr ->
                    for (i in 0 until minOf(arr.length(), 6)) {
                        val name = arr.optJSONObject(i)?.optString("name").orEmpty()
                        if (name.isNotBlank()) add(name)
                    }
                }
            }

            val items = mutableListOf(
                MediaCatalogItem(
                    title = title,
                    year = year,
                    genres = genres,
                    actors = actors,
                    synopsis = synopsis,
                    rating = rating,
                    reviewNote = rating?.let { "Średnia widzów TMDB: ${String.format(Locale.US, "%.1f", it)}/10." } ?: ""
                )
            )

            detail.optJSONObject("similar")?.optJSONArray("results")?.let { arr ->
                for (i in 0 until minOf(arr.length(), 5)) {
                    val s = arr.optJSONObject(i) ?: continue
                    val sTitle = s.optString("title").ifBlank { s.optString("name") }
                    if (sTitle.isBlank()) continue
                    val sYear = s.optString("release_date").ifBlank { s.optString("first_air_date") }.take(4).toIntOrNull()
                    items.add(
                        MediaCatalogItem(
                            title = sTitle,
                            year = sYear,
                            genres = genres
                        )
                    )
                }
            }

            items
        }.getOrDefault(emptyList())
    }

    private fun getJson(urlStr: String): JSONObject? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4500
            readTimeout = 5500
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }
}