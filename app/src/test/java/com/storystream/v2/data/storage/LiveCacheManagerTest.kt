package com.storystream.v2.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LiveCacheManagerTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `measures and clears nested files`() {
        val directory = folder.root.resolve("live")
        directory.resolve("session").mkdirs()
        directory.resolve("a.mp3").writeBytes(ByteArray(100))
        directory.resolve("session/b.mp3").writeBytes(ByteArray(50))
        val manager = LiveCacheManager(directory)

        assertEquals(150L, manager.cacheSizeBytes())
        assertTrue(manager.clearCache())
        assertEquals(0L, manager.cacheSizeBytes())
        assertTrue(directory.exists())
    }

    @Test
    fun `a cache that was never created is empty`() {
        val manager = LiveCacheManager(folder.root.resolve("missing"))

        assertEquals(0L, manager.cacheSizeBytes())
        assertTrue(manager.clearCache())
    }

    @Test
    fun `formats byte counts`() {
        assertEquals("0 B", LiveCacheManager.formatBytes(0))
        assertEquals("1023 B", LiveCacheManager.formatBytes(1023))
        assertEquals("1.5 KB", LiveCacheManager.formatBytes(1536))
        assertEquals("2.0 MB", LiveCacheManager.formatBytes(2L * 1024 * 1024))
        assertEquals("3.0 GB", LiveCacheManager.formatBytes(3L * 1024 * 1024 * 1024))
    }
}
