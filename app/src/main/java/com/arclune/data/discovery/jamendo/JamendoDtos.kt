package com.arclune.data.discovery.jamendo

import com.google.gson.annotations.SerializedName

data class JamendoSearchResponse(
    @SerializedName("headers") val headers: JamendoHeaders,
    @SerializedName("results") val results: List<JamendoTrackDto>
)

data class JamendoHeaders(
    @SerializedName("status") val status: String,
    @SerializedName("code") val code: Int,
    @SerializedName("error_message") val errorMessage: String,
    @SerializedName("warnings") val warnings: String,
    @SerializedName("results_count") val resultsCount: Int
)

data class JamendoTrackDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("duration") val duration: Int,
    @SerializedName("artist_id") val artistId: String,
    @SerializedName("artist_name") val artistName: String,
    @SerializedName("artist_idstr") val artistIdStr: String,
    @SerializedName("album_name") val albumName: String?,
    @SerializedName("album_id") val albumId: String?,
    @SerializedName("license_ccurl") val licenseCcurl: String?,
    @SerializedName("position") val position: Int?,
    @SerializedName("releasedate") val releaseDate: String?,
    @SerializedName("album_image") val albumImage: String?,
    @SerializedName("audio") val audio: String?,
    @SerializedName("audiodownload") val audioDownload: String?,
    @SerializedName("prourl") val proUrl: String?,
    @SerializedName("shorturl") val shortUrl: String?,
    @SerializedName("shareurl") val shareUrl: String?,
    @SerializedName("waveform") val waveform: String?,
    @SerializedName("image") val image: String?,
    @SerializedName("musicinfo") val musicInfo: JamendoMusicInfo?,
    @SerializedName("audiodownload_allowed") val audioDownloadAllowed: Boolean?,
    @SerializedName("content_id_free") val contentIdFree: Boolean
)

data class JamendoMusicInfo(
    @SerializedName("vocalinstrumental") val vocalInstrumental: String?,
    @SerializedName("lang") val lang: String?,
    @SerializedName("gender") val gender: String?,
    @SerializedName("acousticelectric") val acousticElectric: String?,
    @SerializedName("speed") val speed: String?,
    @SerializedName("tags") val tags: JamendoTags?
)

data class JamendoTags(
    @SerializedName("genres") val genres: List<String>?,
    @SerializedName("instruments") val instruments: List<String>?,
    @SerializedName("vartags") val varTags: List<String>?
)