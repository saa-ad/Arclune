package com.arclune.data.discovery.ccmixter

import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Official ccMixter public API (`https://ccmixter.org/api/query`).
 *
 * - Free-text search: `f=json&q=<term>&limit=N`
 * - Empty term returns an empty list (verified) — treat blank term as empty result.
 * - Single upload lookup: `f=json&ids=<upload_id>`
 * - Tag filtering: `tags=<tag>` is also supported.
 */
interface CcMixterApiService {

    @GET("api/query")
    suspend fun query(
        @Query("f") format: String = "json",
        @Query("q") q: String?,
        @Query("limit") limit: Int
    ): List<CcMixterUpload>

    @GET("api/query")
    suspend fun getById(
        @Query("f") format: String = "json",
        @Query("ids") ids: String
    ): List<CcMixterUpload>
}