package com.storystream.v2.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SourceType { EPUB, PDF, TXT, WEB }

enum class ChapterAudioStatus { NONE, QUEUED, GENERATING, READY, ERROR }

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceType: SourceType,
    val isArchived: Boolean = false,
    val bookmarkChapterId: String? = null,
    val bookmarkSentenceIndex: Int = 0,
    val previousBookmarkChapterId: String? = null,
    val previousBookmarkSentenceIndex: Int = 0,
    val playbackSpeed: Float? = null,
    val siteProfileId: String? = null,
    val lastSourceUrl: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** [id] is a UUID that also names the chapter's audio directory, so it never changes. */
@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId"), Index("bookId", "orderIndex")],
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val orderIndex: Int,
    val title: String,
    val rawText: String,
    val cleanedText: String? = null,
    val audioStatus: ChapterAudioStatus = ChapterAudioStatus.NONE,
    val sentenceCount: Int = 0,
    val audioSentenceCount: Int = 0,
    val audioSizeBytes: Long = 0L,
    val updatedAt: Long,
    /** The cleaned text was typed by hand, so batch cleaning leaves it alone. */
    val isManuallyEdited: Boolean = false,
)

/** How to read one website: where its text is and, optionally, where its next-chapter link is. */
@Entity(tableName = "site_profiles", indices = [Index(value = ["host"], unique = true)])
data class SiteProfileEntity(
    @PrimaryKey val id: String,
    /** Lowercase, without a leading "www.". */
    val host: String,
    val name: String,
    val contentSelector: String,
    val nextChapterSelector: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A page the in-app browser has visited or bookmarked. */
@Entity(
    tableName = "browser_entries",
    indices = [Index(value = ["url"], unique = true), Index(value = ["isBookmark", "lastVisitedAt"])],
)
data class BrowserEntryEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val isBookmark: Boolean = false,
    val lastVisitedAt: Long,
)

/** A find-and-replace substitution. A null [bookId] applies it to every book. */
@Entity(tableName = "pronunciation_rules", indices = [Index("bookId")])
data class PronunciationRuleEntity(
    @PrimaryKey val id: String,
    val bookId: String? = null,
    val pattern: String,
    /** Empty removes the matched text. */
    val replacement: String,
    val isRegex: Boolean = false,
    val ignoreCase: Boolean = true,
    val wholeWord: Boolean = true,
    val isEnabled: Boolean = true,
    val createdAt: Long,
)

/** A book as listed on the home screen. Carries no chapter text. */
data class BookSummary(
    val id: String,
    val title: String,
    val sourceType: SourceType,
    val isArchived: Boolean,
    val bookmarkChapterId: String?,
    val bookmarkSentenceIndex: Int,
    val totalChapters: Int,
    val readyChapters: Int,
    val totalAudioBytes: Long,
    val updatedAt: Long,
)

/** What is needed to recognize a new page as belonging to a web book. */
data class WebBookMatchCandidate(
    val id: String,
    val title: String,
    val lastSourceUrl: String?,
    val siteProfileId: String?,
)

/** A chapter without its text. */
data class ChapterSummary(
    val id: String,
    val bookId: String,
    val orderIndex: Int,
    val title: String,
    val audioStatus: ChapterAudioStatus,
    val sentenceCount: Int,
    val audioSentenceCount: Int,
    val audioSizeBytes: Long,
    val updatedAt: Long,
    val isManuallyEdited: Boolean = false,
)
