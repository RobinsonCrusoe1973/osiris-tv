package com.arczi.osiris

data class XtreamCredentials(
    val serverUrl: String,
    val username: String,
    val password: String
)

data class ChannelItem(
    val streamId: Int,
    val name: String,
    val streamUrl: String,
    val categoryName: String,
    val logoUrl: String? = null,
    val is4kHdr: Boolean = false
)

data class EpgProgram(
    val id: String,
    val title: String,
    val description: String,
    val startTime: Long,
    val endTime: Long
)
