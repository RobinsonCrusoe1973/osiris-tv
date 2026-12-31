package com.arczi.osiris

import java.util.LinkedHashMap

object OsirisLiveChannelCache {
    data class Entry(
        val id: String,
        val displayName: String,
        val iconUrl: String,
        val url: String
    )

    @Volatile
    var categoryLabel: String = "Ogólne"

    val groups: LinkedHashMap<String, List<Entry>> = linkedMapOf()

    @Synchronized
    fun setCategoryChannels(label: String, list: List<Triple<String, String, String>>) {
        setCategoryChannelsWithIcons(label, list.map { (id, name, url) -> Entry(id, name, "", url) })
    }

    @Synchronized
    fun setCategoryChannelsWithIcons(label: String, entries: List<Entry>) {
        val cleanLabel = label.ifBlank { "Ogólne" }
        categoryLabel = cleanLabel
        groups[cleanLabel] = entries
    }
}