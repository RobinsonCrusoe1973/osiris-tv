package com.arczi.osiris

class AiAssistantManager {
    fun recommendChannels(history: List<ChannelItem>, allChannels: List<ChannelItem>): List<ChannelItem> {
        val preferredCategories = history.map { it.categoryName }.toSet()
        return allChannels.filter { it.categoryName in preferredCategories }.take(10)
    }

    fun translateEpg(text: String, targetLang: String): String {
        // Punkt podłączenia pod lokalne API (np. Ollama) lub chmurę
        return "[$targetLang] $text"
    }

    fun searchVoiceQuery(query: String, channels: List<ChannelItem>): List<ChannelItem> {
        val q = query.lowercase()
        return channels.filter { it.name.lowercase().contains(q) || it.categoryName.lowercase().contains(q) }
    }
}