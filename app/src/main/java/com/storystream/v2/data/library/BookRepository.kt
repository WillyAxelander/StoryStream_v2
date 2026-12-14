package com.storystream.v2.data.library

import androidx.room.withTransaction
import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.BookSummary
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterEntity
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.db.SourceType
import com.storystream.v2.data.db.StoryStreamDatabase
import com.storystream.v2.data.db.WebBookMatchCandidate
import com.storystream.v2.data.generation.GenerationBookStore
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.domain.cleaning.CleaningConfig
import com.storystream.v2.domain.cleaning.TextCleaningPipeline
import com.storystream.v2.domain.importer.ImportedBook
import com.storystream.v2.domain.importer.ImportedChapter
import com.storystream.v2.domain.text.SentenceSplitter
import com.storystream.v2.player.BookPlaybackStore
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class LibrarySortOrder { LAST_UPDATED, ALPHABETICAL }

data class CleanBookResult(val updatedChapters: Int, val skippedManualChapters: Int)

/**
 * The library of books. Where a change touches both the database and the disk, the database goes
 * first: a failure in between leaves unused files behind rather than rows pointing at missing audio.
 */
class BookRepository(
    private val database: StoryStreamDatabase,
    private val audioStorage: BookAudioStorage,
    private val sentenceSplitter: SentenceSplitter,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val textCleaningPipeline: TextCleaningPipeline = TextCleaningPipeline(),
) : GenerationBookStore, BookPlaybackStore {
    private val bookDao = database.bookDao()
    private val chapterDao = database.chapterDao()
    private val pronunciationRuleDao = database.pronunciationRuleDao()

    fun observeBooks(includeArchived: Boolean, sortOrder: LibrarySortOrder): Flow<List<BookSummary>> =
        when (sortOrder) {
            LibrarySortOrder.LAST_UPDATED -> bookDao.observeBookSummariesByUpdated(includeArchived)
            LibrarySortOrder.ALPHABETICAL -> bookDao.observeBookSummariesAlphabetical(includeArchived)
        }

    fun observeTotalLibraryAudioBytes(): Flow<Long> = bookDao.observeTotalAudioBytes()

    fun observeBook(bookId: String): Flow<BookEntity?> = bookDao.observeBook(bookId)

    fun observeChapters(bookId: String): Flow<List<ChapterSummary>> = chapterDao.observeChapterSummaries(bookId)

    override suspend fun getBook(bookId: String): BookEntity? = bookDao.getBook(bookId)

    override suspend fun getChapter(chapterId: String): ChapterEntity? = chapterDao.getChapter(chapterId)

    override suspend fun getChapterSummaries(bookId: String): List<ChapterSummary> =
        chapterDao.getChapterSummaries(bookId)

    override suspend fun updateChapterAudioState(
        chapterId: String,
        status: ChapterAudioStatus,
        audioSentenceCount: Int,
        audioSizeBytes: Long,
    ) = chapterDao.updateAudioState(chapterId, status, audioSentenceCount, audioSizeBytes, now())

    override suspend fun resetInterruptedGeneration() = chapterDao.resetInterruptedGeneration()

    suspend fun getChapterByOrder(bookId: String, orderIndex: Int): ChapterEntity? =
        chapterDao.getChapterByOrder(bookId, orderIndex)

    /** Returns the new book's ID. */
    suspend fun importBook(imported: ImportedBook): String = withContext(ioDispatcher) {
        val now = now()
        val book = BookEntity(
            id = newId(),
            title = imported.title,
            sourceType = imported.sourceType,
            createdAt = now,
            updatedAt = now,
        )
        val chapters = imported.chapters.mapIndexed { index, chapter ->
            newChapter(book.id, index, chapter.title, chapter.rawText, now)
        }
        database.withTransaction {
            bookDao.insertBook(book)
            chapterDao.insertChapters(chapters)
        }
        book.id
    }

    /** Unarchived web books, most recently updated first. */
    fun observeActiveWebBooks(): Flow<List<BookSummary>> =
        bookDao.observeBookSummariesByUpdated(includeArchived = false)
            .map { books -> books.filter { it.sourceType == SourceType.WEB } }

    /** Unarchived web books with a saved page, most recently updated first. */
    fun observeWebBookMatchCandidates(): Flow<List<WebBookMatchCandidate>> = bookDao.observeWebBookMatchCandidates()

    /** Creates a web book from its first page. Returns the new book's ID. */
    suspend fun createWebBook(
        title: String,
        chapterTitle: String,
        rawText: String,
        sourceUrl: String,
        siteProfileId: String?,
    ): String = withContext(ioDispatcher) {
        val now = now()
        val bookTitle = title.trim().ifEmpty { chapterTitle.trim() }.ifEmpty { "Web Book" }
        val book = BookEntity(
            id = newId(),
            title = bookTitle,
            sourceType = SourceType.WEB,
            siteProfileId = siteProfileId,
            lastSourceUrl = sourceUrl,
            createdAt = now,
            updatedAt = now,
        )
        val chapter = newChapter(book.id, 0, chapterTitle.trim().ifEmpty { bookTitle }, rawText, now)
        database.withTransaction {
            bookDao.insertBook(book)
            chapterDao.insertChapters(listOf(chapter))
        }
        book.id
    }

    /**
     * Adds a chapter at the end of an unarchived book and returns its ID. A null [sourceUrl] keeps
     * the book's last source URL.
     */
    suspend fun appendChapterToBook(
        bookId: String,
        chapterTitle: String,
        rawText: String,
        sourceUrl: String? = null,
    ): String = withContext(ioDispatcher) {
        database.withTransaction {
            val book = requireNotNull(bookDao.getBook(bookId)) { "No book with ID $bookId" }
            require(!book.isArchived) { "Book $bookId is archived" }
            val now = now()
            val orderIndex = (chapterDao.getMaxOrderIndex(bookId) ?: -1) + 1
            val title = chapterTitle.trim().ifEmpty { "Chapter ${orderIndex + 1}" }
            val chapter = newChapter(bookId, orderIndex, title, rawText, now)
            chapterDao.insertChapters(listOf(chapter))
            bookDao.updateLastSourceUrl(bookId, sourceUrl, now)
            chapter.id
        }
    }

    /** A blank title is ignored. */
    suspend fun renameBook(bookId: String, newTitle: String) {
        val title = newTitle.trim()
        if (title.isNotEmpty()) bookDao.updateTitle(bookId, title, now())
    }

    /** Permanently removes the audio and chapter text, keeping the book as a "finished" record. */
    suspend fun archiveBook(bookId: String): Unit = withContext(ioDispatcher) {
        database.withTransaction {
            val now = now()
            chapterDao.deleteChaptersForBook(bookId)
            pronunciationRuleDao.deleteForBook(bookId)
            bookDao.updateBookmark(bookId, null, 0, null, 0, now)
            bookDao.updateArchived(bookId, true, now)
        }
        audioStorage.deleteBookAudio(bookId)
    }

    suspend fun deleteBook(bookId: String): Unit = withContext(ioDispatcher) {
        database.withTransaction {
            pronunciationRuleDao.deleteForBook(bookId)
            bookDao.deleteBook(bookId)
        }
        audioStorage.deleteBookAudio(bookId)
    }

    /**
     * Replaces a chapter with [parts], in its place. Only that chapter's audio is deleted. A bookmark
     * on it moves to the start of the first part. Parts of a hand-edited chapter stay protected from
     * batch cleaning. Returns how many chapters were created: 0 if there are fewer than two parts
     * or the chapter is gone.
     */
    suspend fun splitChapter(bookId: String, chapterId: String, parts: List<ImportedChapter>): Int =
        withContext(ioDispatcher) {
            if (parts.size < 2) return@withContext 0
            val created = database.withTransaction {
                val chapters = chapterDao.getChapterSummaries(bookId)
                val position = chapters.indexOfFirst { it.id == chapterId }
                if (position < 0) return@withTransaction 0

                val isManuallyEdited = chapters[position].isManuallyEdited
                val now = now()
                val replacements = parts.mapIndexed { offset, part ->
                    val chapter = newChapter(bookId, position + offset, part.title, part.rawText, now)
                    if (isManuallyEdited) {
                        chapter.copy(cleanedText = part.rawText, isManuallyEdited = true)
                    } else {
                        chapter
                    }
                }
                chapterDao.deleteChapter(chapterId)
                chapters.filterNot { it.id == chapterId }.forEachIndexed { index, chapter ->
                    val order = if (index < position) index else index + replacements.size
                    if (chapter.orderIndex != order) chapterDao.updateOrderIndex(chapter.id, order)
                }
                chapterDao.insertChapters(replacements)

                val book = bookDao.getBook(bookId)
                val currentSplit = book?.bookmarkChapterId == chapterId
                val previousSplit = book?.previousBookmarkChapterId == chapterId
                if (book != null && (currentSplit || previousSplit)) {
                    val first = replacements.first().id
                    bookDao.updateBookmark(
                        bookId = bookId,
                        chapterId = if (currentSplit) first else book.bookmarkChapterId,
                        sentenceIndex = if (currentSplit) 0 else book.bookmarkSentenceIndex,
                        prevChapterId = if (previousSplit) first else book.previousBookmarkChapterId,
                        prevSentenceIndex = if (previousSplit) 0 else book.previousBookmarkSentenceIndex,
                        updatedAt = now,
                    )
                } else {
                    bookDao.touch(bookId, now)
                }
                replacements.size
            }
            if (created > 0) audioStorage.deleteChapterAudio(bookId, chapterId)
            created
        }

    /** Keeps the chapter's text. */
    suspend fun deleteChapterAudio(bookId: String, chapterId: String): Unit = withContext(ioDispatcher) {
        chapterDao.updateAudioState(chapterId, ChapterAudioStatus.NONE, 0, 0L, now())
        audioStorage.deleteChapterAudio(bookId, chapterId)
    }

    /** Clears the audio of the chapters before the bookmarked one. Returns how many were cleared. */
    suspend fun clearFinishedChaptersAudio(bookId: String): Int = withContext(ioDispatcher) {
        val bookmarkId = bookDao.getBook(bookId)?.bookmarkChapterId ?: return@withContext 0
        val chapters = chapterDao.getChapterSummaries(bookId)
        val bookmarkOrder = chapters.firstOrNull { it.id == bookmarkId }?.orderIndex ?: return@withContext 0
        val finished = chapters
            .filter { it.orderIndex < bookmarkOrder }
            .filter { it.audioSizeBytes > 0 || it.audioStatus != ChapterAudioStatus.NONE }
            .map { it.id }
        database.withTransaction {
            val now = now()
            finished.chunked(MAX_QUERY_VARIABLES).forEach { chapterDao.resetAudioMetadata(it, now) }
        }
        finished.forEach { audioStorage.deleteChapterAudio(bookId, it) }
        finished.size
    }

    /**
     * Deletes a chapter and closes the gap in the order. A bookmark on it moves to the start of the
     * chapter that takes its place, or of the new last chapter.
     */
    suspend fun deleteChapter(bookId: String, chapterId: String): Unit = withContext(ioDispatcher) {
        database.withTransaction {
            val chapters = chapterDao.getChapterSummaries(bookId)
            val deletedPosition = chapters.indexOfFirst { it.id == chapterId }
            if (deletedPosition < 0) return@withTransaction

            chapterDao.deleteChapter(chapterId)
            val remaining = chapters.filterNot { it.id == chapterId }
            remaining.forEachIndexed { index, chapter ->
                if (chapter.orderIndex != index) chapterDao.updateOrderIndex(chapter.id, index)
            }

            val book = bookDao.getBook(bookId) ?: return@withTransaction
            val currentDeleted = book.bookmarkChapterId == chapterId
            val previousDeleted = book.previousBookmarkChapterId == chapterId
            if (currentDeleted || previousDeleted) {
                val successor = remaining.getOrNull(deletedPosition) ?: remaining.lastOrNull()
                bookDao.updateBookmark(
                    bookId = bookId,
                    chapterId = if (currentDeleted) successor?.id else book.bookmarkChapterId,
                    sentenceIndex = if (currentDeleted) 0 else book.bookmarkSentenceIndex,
                    prevChapterId = book.previousBookmarkChapterId.takeUnless { previousDeleted },
                    prevSentenceIndex = if (previousDeleted) 0 else book.previousBookmarkSentenceIndex,
                    updatedAt = now(),
                )
            }
        }
        audioStorage.deleteChapterAudio(bookId, chapterId)
    }

    /**
     * Cleans every chapter from its raw text, leaving hand-edited ones alone unless
     * [overwriteManualEdits] is set. Audio of chapters whose sentences change is removed.
     */
    suspend fun applyCleaningToBook(
        bookId: String,
        config: CleaningConfig,
        overwriteManualEdits: Boolean = false,
    ): CleanBookResult = withContext(ioDispatcher) {
        val staleAudio = mutableListOf<String>()
        val result = database.withTransaction {
            val chapters = chapterDao.getChaptersForBook(bookId)
            val targets = chapters.filter { overwriteManualEdits || !it.isManuallyEdited }
            val now = now()
            for (chapter in targets) {
                val cleaned = textCleaningPipeline.clean(chapter.rawText, config)
                if (replaceText(chapter, cleaned, isManuallyEdited = false, now)) staleAudio += chapter.id
            }
            if (targets.isNotEmpty()) bookDao.touch(bookId, now)
            CleanBookResult(targets.size, chapters.size - targets.size)
        }
        staleAudio.forEach { audioStorage.deleteChapterAudio(bookId, it) }
        result
    }

    /** Audio of the chapter is removed if its sentences change. */
    suspend fun saveManualChapterEdit(bookId: String, chapterId: String, editedText: String) =
        updateSingleChapterText(bookId, chapterId, editedText, isManuallyEdited = true)

    /** Audio of the chapter is removed if its sentences change. */
    suspend fun resetChapterToRaw(bookId: String, chapterId: String) =
        updateSingleChapterText(bookId, chapterId, cleanedText = null, isManuallyEdited = false)

    /**
     * Deletes the chapters with nothing to read and closes the gaps in the order. A bookmark on one
     * moves to the start of the next remaining chapter, or of the last one; a previous bookmark on
     * one is dropped. Returns how many were deleted.
     */
    suspend fun removeEmptyChapters(bookId: String): Int = withContext(ioDispatcher) {
        val removed = database.withTransaction {
            val chapters = chapterDao.getChaptersForBook(bookId)
            val (empty, remaining) = chapters.partition {
                sentenceSplitter.split(it.cleanedText ?: it.rawText).isEmpty()
            }
            val removedIds = empty.map { it.id }
            if (removedIds.isEmpty()) return@withTransaction removedIds

            removedIds.forEach { chapterDao.deleteChapter(it) }
            remaining.forEachIndexed { index, chapter ->
                if (chapter.orderIndex != index) chapterDao.updateOrderIndex(chapter.id, index)
            }

            val book = bookDao.getBook(bookId) ?: return@withTransaction removedIds
            val now = now()
            val currentRemoved = book.bookmarkChapterId in removedIds
            val previousRemoved = book.previousBookmarkChapterId in removedIds
            if (currentRemoved || previousRemoved) {
                val oldPosition = chapters.indexOfFirst { it.id == book.bookmarkChapterId }
                val successor = chapters.drop(oldPosition + 1).firstOrNull { it.id !in removedIds }
                    ?: remaining.lastOrNull()
                bookDao.updateBookmark(
                    bookId = bookId,
                    chapterId = if (currentRemoved) successor?.id else book.bookmarkChapterId,
                    sentenceIndex = if (currentRemoved) 0 else book.bookmarkSentenceIndex,
                    prevChapterId = book.previousBookmarkChapterId.takeUnless { previousRemoved },
                    prevSentenceIndex = if (previousRemoved) 0 else book.previousBookmarkSentenceIndex,
                    updatedAt = now,
                )
            } else {
                bookDao.touch(bookId, now)
            }
            removedIds
        }
        removed.forEach { audioStorage.deleteChapterAudio(bookId, it) }
        removed.size
    }

    /**
     * Saves the reading position. A jump (another chapter, or more than [JUMP_THRESHOLD_SENTENCES]
     * sentences away) keeps the old position as the previous bookmark. [isContinuation] marks
     * ordinary progress into the next chapter, which is not a jump.
     */
    override suspend fun saveProtectedBookmark(
        bookId: String,
        chapterId: String,
        sentenceIndex: Int,
        isContinuation: Boolean,
    ): Unit =
        database.withTransaction {
            val book = bookDao.getBook(bookId) ?: return@withTransaction
            val isJump = !isContinuation && book.bookmarkChapterId != null &&
                (book.bookmarkChapterId != chapterId ||
                    abs(sentenceIndex - book.bookmarkSentenceIndex) > JUMP_THRESHOLD_SENTENCES)
            bookDao.updateBookmark(
                bookId = bookId,
                chapterId = chapterId,
                sentenceIndex = sentenceIndex,
                prevChapterId = if (isJump) book.bookmarkChapterId else book.previousBookmarkChapterId,
                prevSentenceIndex = if (isJump) book.bookmarkSentenceIndex else book.previousBookmarkSentenceIndex,
                updatedAt = now(),
            )
        }

    /**
     * Swaps the bookmark with the previous one, so a restore can itself be undone.
     * Returns false if there is no previous bookmark to go back to.
     */
    override suspend fun restorePreviousBookmark(bookId: String): Boolean =
        database.withTransaction {
            val book = bookDao.getBook(bookId) ?: return@withTransaction false
            val previousId = book.previousBookmarkChapterId ?: return@withTransaction false
            if (chapterDao.getChapter(previousId) == null) return@withTransaction false
            bookDao.updateBookmark(
                bookId = bookId,
                chapterId = previousId,
                sentenceIndex = book.previousBookmarkSentenceIndex,
                prevChapterId = book.bookmarkChapterId,
                prevSentenceIndex = book.bookmarkSentenceIndex,
                updatedAt = now(),
            )
            true
        }

    /** Null goes back to the default speed. */
    override suspend fun setBookPlaybackSpeed(bookId: String, speed: Float?) {
        bookDao.updatePlaybackSpeed(bookId, speed, now())
    }

    private suspend fun updateSingleChapterText(
        bookId: String,
        chapterId: String,
        cleanedText: String?,
        isManuallyEdited: Boolean,
    ): Unit = withContext(ioDispatcher) {
        val audioIsStale = database.withTransaction {
            val chapter = chapterDao.getChapter(chapterId)?.takeIf { it.bookId == bookId }
                ?: return@withTransaction false
            val now = now()
            bookDao.touch(bookId, now)
            replaceText(chapter, cleanedText, isManuallyEdited, now)
        }
        if (audioIsStale) audioStorage.deleteChapterAudio(bookId, chapterId)
    }

    /**
     * Writes a chapter's new text; call inside a transaction. Audio is stored by sentence number, so
     * if the sentences change, its metadata is reset and true is returned: delete the files too.
     */
    private suspend fun replaceText(
        chapter: ChapterEntity,
        cleanedText: String?,
        isManuallyEdited: Boolean,
        now: Long,
    ): Boolean {
        val oldSentences = sentenceSplitter.split(chapter.cleanedText ?: chapter.rawText)
        val newSentences = sentenceSplitter.split(cleanedText ?: chapter.rawText)
        chapterDao.updateChapterText(chapter.id, cleanedText, newSentences.size, isManuallyEdited, now)
        if (oldSentences == newSentences) return false
        chapterDao.updateAudioState(chapter.id, ChapterAudioStatus.NONE, 0, 0L, now)
        return true
    }

    private fun newChapter(bookId: String, orderIndex: Int, title: String, rawText: String, now: Long) =
        ChapterEntity(
            id = newId(),
            bookId = bookId,
            orderIndex = orderIndex,
            title = title,
            rawText = rawText,
            sentenceCount = sentenceSplitter.split(rawText).size,
            updatedAt = now,
        )

    private fun now(): Long = System.currentTimeMillis()

    private fun newId(): String = UUID.randomUUID().toString()

    private companion object {
        const val JUMP_THRESHOLD_SENTENCES = 3

        /** Older SQLite versions accept at most 999 variables in one statement. */
        const val MAX_QUERY_VARIABLES = 900
    }
}
