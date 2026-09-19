package com.arclune.domain.model

import com.arclune.core.model.MediaId

data class Artist(
    val id: MediaId,
    val name: String,
    val songCount: Int,
    val albumCount: Int
)
