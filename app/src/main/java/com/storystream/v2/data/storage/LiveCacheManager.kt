package com.storystream.v2.data.storage

import java.io.File
import java.util.Locale

/** The temporary audio cache of Live mode. Both file operations block, so call them off the main thread. */
class LiveCacheManager(private val directory: File) {

    fun cacheSizeBytes(): Long =
        directory.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** Where one Live session keeps its audio. The directory is not created here. */
    fun sessionDir(sessionId: String): File = File(directory, sessionId)

    /** Empties the cache, keeping the directory itself. Returns false if anything could not be deleted. */
    fun clearCache(): Boolean =
        directory.listFiles().orEmpty().fold(true) { allDeleted, file ->
            file.deleteRecursively() && allDeleted
        }

    companion object {
        const val DIRECTORY_NAME = "live_tts_cache"

        private val UNITS = listOf("KB", "MB", "GB", "TB")

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            var value = bytes / 1024.0
            var unit = 0
            while (value >= 1024 && unit < UNITS.lastIndex) {
                value /= 1024
                unit++
            }
            return String.format(Locale.US, "%.1f %s", value, UNITS[unit])
        }
    }
}
