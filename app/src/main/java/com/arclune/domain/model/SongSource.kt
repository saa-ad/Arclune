package com.arclune.domain.model

enum class SongSource {
    DEVICE,
    ARCLUNE_DOWNLOAD,
    /** iTunes 30-second authorized preview. Played transiently; never stored in local library. */
    PREVIEW
}
