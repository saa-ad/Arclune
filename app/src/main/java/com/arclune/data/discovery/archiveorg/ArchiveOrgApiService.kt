package com.arclune.data.discovery.archiveorg

import com.google.gson.JsonElement
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Official public Internet Archive API.
 *
 * - Search: https://archive.org/advancedsearch.php
 * - Metadata: https://archive.org/metadata/<identifier>  (NO ".json" suffix — see below)
 *
 * Verified behavior (2026): `https://archive.org/metadata/<id>.json` returns an empty
 * body while the same URL WITHOUT the suffix returns the full metadata + file list.
 * The suffix is therefore never appended.
 */
interface ArchiveOrgApiService {

    @GET("advancedsearch.php")
    suspend fun search(
        @Query("q") query: String,
        @Query("fl[]") fields: String,
        @Query("rows") rows: Int,
        @Query("page") page: Int = 1,
        @Query("output") output: String = "json"
    ): ArchiveOrgSearchResponse

    /**
     * Most-downloaded audio (trending). Uses the documented advancedsearch
     * `sort[]` parameter — no query terms, ordered by download count.
     */
    @GET("advancedsearch.php")
    suspend fun trending(
        @Query("q") query: String,
        @Query("fl[]") fields: String,
        @Query("rows") rows: Int,
        @Query("sort[]") sort: String = "downloads desc",
        @Query("output") output: String = "json"
    ): ArchiveOrgSearchResponse

    @GET("metadata/{identifier}")
    suspend fun getMetadata(@Path("identifier") identifier: String): ArchiveOrgMetadataResponse
}

data class ArchiveOrgSearchResponse(
    val response: ArchiveOrgSearchBody? = null
)

data class ArchiveOrgSearchBody(
    val numFound: Int = 0,
    val start: Int = 0,
    val docs: List<ArchiveOrgDoc> = emptyList()
)

data class ArchiveOrgDoc(
    val identifier: String? = null,
    val title: String? = null,
    /** String in most records, but can be an array in some items — parsed defensively. */
    val creator: JsonElement? = null,
    val mediatype: String? = null,
    val year: JsonElement? = null,
    val licenseurl: String? = null,
    val collection: List<String>? = null,
    val description: String? = null
)

data class ArchiveOrgMetadataResponse(
    val metadata: ArchiveOrgMetadata? = null,
    val files: List<ArchiveOrgFile> = emptyList()
)

data class ArchiveOrgMetadata(
    val identifier: String? = null,
    val title: String? = null,
    val creator: JsonElement? = null,
    val mediatype: String? = null,
    val licenseurl: String? = null,
    val year: JsonElement? = null,
    val date: String? = null,
    val description: String? = null
)

data class ArchiveOrgFile(
    val name: String? = null,
    val format: String? = null,
    /** Duration in seconds (e.g. "1140") when the item supplies it. */
    val length: String? = null,
    val size: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val track: String? = null
)