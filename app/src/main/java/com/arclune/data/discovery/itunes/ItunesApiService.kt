package com.arclune.data.discovery.itunes

import retrofit2.http.GET
import retrofit2.http.Query

interface ItunesApiService {

    @GET("search")
    suspend fun search(
        @Query("term") term: String,
        @Query("media") media: String = "music",
        @Query("entity") entity: String = "song",
        @Query("limit") limit: Int = 25,
        @Query("country") country: String? = null
    ): ItunesSearchResponse

    @GET("search")
    suspend fun searchCatalog(
        @Query("term") term: String,
        @Query("media") media: String = "music",
        @Query("entity") entity: String = "song",
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("country") country: String? = null
    ): ItunesSearchResponse

    @GET("lookup")
    suspend fun lookup(
        @Query("id") id: String,
        @Query("media") media: String = "music",
        @Query("entity") entity: String? = null,
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0,
        @Query("country") country: String? = null
    ): ItunesSearchResponse
}
