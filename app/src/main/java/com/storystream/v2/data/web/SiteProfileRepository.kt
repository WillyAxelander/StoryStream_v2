package com.storystream.v2.data.web

import com.storystream.v2.data.db.SiteProfileDao
import com.storystream.v2.data.db.SiteProfileEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Saved site profiles, one per host. */
class SiteProfileRepository(private val dao: SiteProfileDao) {
    private val writeLock = Mutex()

    fun observeProfiles(): Flow<List<SiteProfileEntity>> = dao.observeAll()

    suspend fun findForUrl(url: String): SiteProfileEntity? =
        UrlHostHelper.extractNormalizedHost(url)?.let { dao.getByHost(it) }

    /**
     * Creates the profile for [url]'s host, or updates its selectors keeping its ID. A blank [name]
     * keeps the existing name, or uses the host.
     *
     * @throws IllegalArgumentException if [url] has no http(s) host or [contentSelector] is blank.
     */
    suspend fun saveProfile(
        url: String,
        name: String?,
        contentSelector: String,
        nextChapterSelector: String?,
    ): SiteProfileEntity {
        val host = requireNotNull(UrlHostHelper.extractNormalizedHost(url)) { "Not a web address: $url" }
        val selector = contentSelector.trim()
        require(selector.isNotEmpty()) { "A content selector is required" }

        return writeLock.withLock {
            val existing = dao.getByHost(host)
            val now = System.currentTimeMillis()
            val profile = SiteProfileEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                host = host,
                name = name?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.name ?: host,
                contentSelector = selector,
                nextChapterSelector = nextChapterSelector?.trim()?.takeIf { it.isNotEmpty() },
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            dao.upsert(profile)
            profile
        }
    }

    suspend fun deleteProfile(id: String) = dao.deleteById(id)
}
