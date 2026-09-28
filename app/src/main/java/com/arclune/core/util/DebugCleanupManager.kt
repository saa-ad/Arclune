package com.arclune.core.util

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Utility managing debug cleanup routines and ensuring reference canonical test files
 * (such as Maikhana.json, Maikhana.lrc, Barsaat.json, Barsaat.lrc) are preserved.
 */
@Singleton
class DebugCleanupManager @Inject constructor() {

    companion object {
        private val PRESERVED_FILENAMES = setOf(
            "maikhana.lrc",
            "maikhana.json",
            "barsaat.lrc",
            "barsaat.json"
        )

        fun shouldPreserve(fileName: String): Boolean {
            return PRESERVED_FILENAMES.contains(fileName.trim().lowercase())
        }

        fun shouldPreserve(file: File): Boolean {
            return shouldPreserve(file.name)
        }
    }

    /**
     * Cleans non-preserved files in [dir], retaining canonical reference test assets.
     */
    fun cleanDirectory(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (file.isDirectory) {
                cleanDirectory(file)
                if (file.listFiles().isNullOrEmpty()) {
                    file.delete()
                }
            } else if (!shouldPreserve(file)) {
                file.delete()
            }
        }
    }
}
