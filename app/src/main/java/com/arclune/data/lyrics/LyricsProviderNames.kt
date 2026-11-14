package com.arclune.data.lyrics

/**
 * Single source of truth for human-readable lyrics provider names.
 * Primary label in Choose lyrics is always the provider name; the format
 * ("Synchronized"/"Plain lyrics") is only a secondary label.
 */
object LyricsProviderNames {

    fun displayName(providerId: String): String = when (providerId.trim().lowercase()) {
        LrcLibLyricsProvider.ID -> "LRCLIB"
        AmllLyricsProvider.ID -> "AMLL"
        NetEaseLyricsProvider.ID -> "NetEase"
        QqMusicLyricsProvider.ID -> "QQ Music"
        KuGouLyricsProvider.ID -> "KuGou"
        JioSaavnLyricsProvider.ID -> "JioSaavn"
        JamendoLyricsProvider.ID -> "Jamendo"
        OvhLyricsProvider.ID -> "Lyrics.ovh"
        YouTubeMusicSearchLyricsProvider.ID -> "YouTube Music"
        "local" -> "Device"
        "bundled" -> "Bundled"
        else -> providerId.trim().takeIf { it.isNotEmpty() }?.replaceFirstChar { c ->
            if (c.isLowerCase()) c.titlecase() else c.toString()
        } ?: providerId
    }
}
