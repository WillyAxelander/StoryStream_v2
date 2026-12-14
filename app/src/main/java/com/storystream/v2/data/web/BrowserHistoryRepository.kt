package com.storystream.v2.data.web

import com.storystream.v2.data.db.BrowserEntryDao
import com.storystream.v2.data.db.BrowserEntryEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The in-app browser's recent pages and bookmarks. Only http(s) pages are kept. */
class BrowserHistoryRepository(private val dao: BrowserEntryDao) {
    // Writes read the entry first, so a visit must not interleave with a bookmark toggle.
    private val writeLock = Mutex()

    fun observeBookmarks(): Flow<List<BrowserEntryEntity>> = dao.observeBookmarks()

    fun observeRecent(): Flow<List<BrowserEntryEntity>> = dao.observeRecent()

    /** A blank [title] keeps the known one. */
    suspend fun recordVisit(url: String, title: String) {
        if (!isWebPage(url)) return
        writeLock.withLock {
            val existing = dao.getByUrl(url)
            dao.upsert(entry(url, title, existing, existing?.isBookmark ?: false))
        }
    }

    /** Returns whether the page is bookmarked now. */
    suspend fun toggleBookmark(url: String, title: String): Boolean {
        if (!isWebPage(url)) return false
        return writeLock.withLock {
            val existing = dao.getByUrl(url)
            val bookmarked = existing?.isBookmark != true
            dao.upsert(entry(url, title, existing, bookmarked))
            bookmarked
        }
    }

    suspend fun isBookmarked(url: String): Boolean = dao.getByUrl(url)?.isBookmark == true

    /** Removes the page from history and bookmarks. */
    suspend fun removeEntry(url: String) = writeLock.withLock { dao.deleteByUrl(url) }

    /** Bookmarks are kept. */
    suspend fun clearHistory() = writeLock.withLock { dao.clearNonBookmarkedHistory() }

    private fun isWebPage(url: String) = UrlHostHelper.extractNormalizedHost(url) != null

    private fun entry(url: String, title: String, existing: BrowserEntryEntity?, isBookmark: Boolean) =
        BrowserEntryEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            url = url,
            title = title.trim().ifEmpty { existing?.title ?: url },
            isBookmark = isBookmark,
            lastVisitedAt = System.currentTimeMillis(),
        )
}
