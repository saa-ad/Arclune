package com.arclune.data.discovery.itunes

import com.google.gson.annotations.SerializedName

data class ItunesSearchResponse(
    @SerializedName("resultCount") val resultCount: Int = 0,
    @SerializedName("results") val results: List<ItunesTrackDto> = emptyList()
)

data class ItunesTrackDto(
    @SerializedName("trackId") val trackId: Long? = null,
    @SerializedName("trackName") val trackName: String? = null,
    @SerializedName("artistName") val artistName: String? = null,
    @SerializedName("collectionName") val collectionName: String? = null,
    @SerializedName("artworkUrl100") val artworkUrl100: String? = null,
    @SerializedName("trackTimeMillis") val trackTimeMillis: Long? = null,
    @SerializedName("previewUrl") val previewUrl: String? = null,
    @SerializedName("wrapperType") val wrapperType: String? = null,
    @SerializedName("kind") val kind: String? = null,
    @SerializedName("collectionId") val collectionId: Long? = null,
    @SerializedName("artistId") val artistId: Long? = null,
    @SerializedName("trackNumber") val trackNumber: Int? = null,
    @SerializedName("trackCount") val trackCount: Int? = null,
    @SerializedName("discNumber") val discNumber: Int? = null,
    @SerializedName("discCount") val discCount: Int? = null,
    @SerializedName("primaryGenreName") val primaryGenreName: String? = null,
    @SerializedName("releaseDate") val releaseDate: String? = null,
    @SerializedName("collectionType") val collectionType: String? = null,
    @SerializedName("primaryGenreId") val primaryGenreId: Long? = null,
    @SerializedName("isrc") val isrc: String? = null
)
