package com.arclune.data.discovery.openverse

import com.google.gson.annotations.SerializedName

data class OpenverseAudioSearchResponse(
    @SerializedName("result_count") val resultCount: Long = 0,
    @SerializedName("page") val page: Int = 1,
    @SerializedName("page_size") val pageSize: Int = 0,
    @SerializedName("results") val results: List<OpenverseAudioResult> = emptyList()
)

data class OpenverseAudioResult(
    val id: String? = null,
    val title: String? = null,
    val creator: String? = null,
    /** Direct audio file URL (playable/downloadable). */
    val url: String? = null,
    val license: String? = null,
    @SerializedName("license_version") val licenseVersion: String? = null,
    @SerializedName("license_url") val licenseUrl: String? = null,
    val provider: String? = null,
    val source: String? = null,
    val category: String? = null,
    val genres: List<String>? = null,
    val filesize: Long? = null,
    val filetype: String? = null,
    /** Thumbnail URL served by Openverse (artwork). */
    val thumbnail: String? = null,
    /** Duration in milliseconds. */
    val duration: Long? = null,
    @SerializedName("audio_set") val audioSet: OpenverseAudioSet? = null,
    @SerializedName("foreign_landing_url") val foreignLandingUrl: String? = null,
    @SerializedName("detail_url") val detailUrl: String? = null
)

data class OpenverseAudioSet(
    val title: String? = null,
    val creator: String? = null
)

data class OpenverseTokenResponse(
    @SerializedName("access_token") val accessToken: String? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null,
    @SerializedName("token_type") val tokenType: String? = null
)