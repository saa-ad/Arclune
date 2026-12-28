package com.arclune.domain.usecase

import com.arclune.data.db.SearchHistoryDao
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Returns recent search queries ordered by most recent first, for offline
 * search-history resume in the Discover UI.
 */
@Singleton
class GetSearchHistoryUseCase @Inject constructor(
    private val searchHistoryDao: SearchHistoryDao
) {

    operator fun invoke(): Flow<List<String>> =
        searchHistoryDao.observeSearchHistory()
}
