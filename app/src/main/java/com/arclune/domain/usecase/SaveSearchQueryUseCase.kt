package com.arclune.domain.usecase

import com.arclune.data.db.SearchHistoryEntity
import com.arclune.data.db.SearchHistoryDao
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves a search query to local history so users can resume recent searches.
 * Works fully offline (Room). Queries are capped at [SearchHistoryDao.MAX_HISTORY_ENTRIES]
 * — older entries are evicted by the caller ([MusicRepositoryImpl]) to keep
 * the table bounded.
 */
@Singleton
class SaveSearchQueryUseCase @Inject constructor(
    private val searchHistoryDao: SearchHistoryDao
) {

    operator suspend fun invoke(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        searchHistoryDao.insert(SearchHistoryEntity(query = trimmed))
    }

    suspend fun delete(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        searchHistoryDao.delete(trimmed)
    }

    suspend fun clearAll() {
        searchHistoryDao.clearAll()
    }
}
