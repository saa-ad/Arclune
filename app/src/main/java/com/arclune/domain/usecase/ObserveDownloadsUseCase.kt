package com.arclune.domain.usecase

import com.arclune.domain.model.Download
import com.arclune.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveDownloadsUseCase @Inject constructor(
    private val downloadRepository: DownloadRepository
) {
    operator fun invoke(): Flow<List<Download>> = downloadRepository.observeDownloads()
}
