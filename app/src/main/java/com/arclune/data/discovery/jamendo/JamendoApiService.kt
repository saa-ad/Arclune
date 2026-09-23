package com.arclune.data.discovery.jamendo

import retrofit2.http.GET
import retrofit2.http.Query

interface JamendoApiService {

    @GET("v3.0/tracks")
    suspend fun search(
        @Query("client_id") clientId: String,
        @Query("format") format: String = "json",
        @Query("limit") limit: Int = 25,
        @Query("search") search: String,
        @Query("audioformat") audioFormat: String = "mp32",
        @Query("audiodlformat") audioDlFormat: String = "mp32",
        @Query("imagesize") imageSize: Int = 300,
        @Query("include") include: String = "musicinfo"
    ): JamendoSearchResponse

    @GET("v3.0/tracks")
    suspend fun getTrack(
        @Query("client_id") clientId: String,
        @Query("format") format: String = "json",
        @Query("id") id: String,
        @Query("audioformat") audioFormat: String = "mp32",
        @Query("audiodlformat") audioDlFormat: String = "mp32",
        @Query("imagesize") imageSize: Int = 300,
        @Query("include") include: String = "musicinfo"
    ): JamendoSearchResponse
}