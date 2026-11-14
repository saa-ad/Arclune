package com.arclune.domain.model

data class Playlist(
    val id: Long,
    val name: String,
    val songCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val coverPath: String? = null,
    val description: String? = null,
    val subtitle: String? = null,
    val isCurated: Boolean = false,
    val curatedId: String? = null
)
