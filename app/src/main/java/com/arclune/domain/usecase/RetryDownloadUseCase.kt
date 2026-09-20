package com.arclune.domain.usecase

import com.arclune.domain.repository.DownloadRepository
import javax.inject.Inject

class RetryDownloadUseCase @Inject constructor(
    private val downloadRepository: DownloadRepository
) {
    suspend operator fun invoke(id: Long) = downloadRepository.retry(id)
}
