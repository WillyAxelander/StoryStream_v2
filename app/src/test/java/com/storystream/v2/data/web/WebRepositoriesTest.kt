package com.storystream.v2.data.web

import com.storystream.v2.data.db.BrowserEntryDao
import com.storystream.v2.data.db.BrowserEntryEntity
import com.storystream.v2.data.db.SiteProfileDao
import com.storystream.v2.data.db.SiteProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRepositoriesTest {

    @Test
    fun savingAProfileAgainKeepsItsIdAndUpdatesSelectors() = runTest {
        val repository = SiteProfileRepository(FakeSiteProfileDao())

        val first = repository.saveProfile("https://www.royalroad.com/a", "Royal Road", ".one", "a.next")
        val second = repository.saveProfile("https://royalroad.com/b", null, ".two", " ")

        assertEquals(first.id, second.id)
        assertEquals(first.createdAt, second.createdAt)
        assertEquals("Royal Road", second.name)
        assertEquals(".two", second.contentSelector)
        assertNull(second.nextChapterSelector)
        assertEquals(second, repository.findForUrl("http://WWW.ROYALROAD.com/c"))
    }

    @Test
    fun visitingKeepsTheBookmarkAndKnownTitle() = runTest {
        val dao = FakeBrowserEntryDao()
        val repository = BrowserHistoryRepository(dao)
        val url = "https://example.com/1"

        assertTrue(repository.toggleBookmark(url, "Title"))
        repository.recordVisit(url, "")

        assertTrue(repository.isBookmarked(url))
        assertEquals("Title", dao.entries.getValue(url).title)
        assertFalse(repository.toggleBookmark(url, "Title"))
    }

    @Test
    fun nonWebPagesAreNotRecorded() = runTest {
        val dao = FakeBrowserEntryDao()
        val repository = BrowserHistoryRepository(dao)

        repository.recordVisit("about:blank", "Blank")

        assertFalse(repository.toggleBookmark("data:text/html,x", "x"))
        assertTrue(dao.entries.isEmpty())
    }

    private class FakeSiteProfileDao : SiteProfileDao {
        private val profiles = mutableMapOf<String, SiteProfileEntity>()

        override fun observeAll(): Flow<List<SiteProfileEntity>> = flowOf(profiles.values.toList())
        override suspend fun getByHost(host: String) = profiles.values.firstOrNull { it.host == host }
        override suspend fun getById(id: String) = profiles[id]
        override suspend fun upsert(profile: SiteProfileEntity) {
            profiles[profile.id] = profile
        }
        override suspend fun deleteById(id: String) {
            profiles.remove(id)
        }
    }

    private class FakeBrowserEntryDao : BrowserEntryDao {
        val entries = mutableMapOf<String, BrowserEntryEntity>()

        override fun observeBookmarks() = flowOf(entries.values.filter { it.isBookmark })
        override fun observeRecent(limit: Int) = flowOf(entries.values.take(limit))
        override suspend fun getByUrl(url: String) = entries[url]
        override suspend fun upsert(entry: BrowserEntryEntity) {
            entries[entry.url] = entry
        }
        override suspend fun setBookmark(url: String, isBookmark: Boolean, updatedAt: Long) {
            entries[url]?.let { entries[url] = it.copy(isBookmark = isBookmark, lastVisitedAt = updatedAt) }
        }
        override suspend fun deleteByUrl(url: String) {
            entries.remove(url)
        }
        override suspend fun clearNonBookmarkedHistory() {
            entries.values.removeAll { !it.isBookmark }
        }
    }
}
