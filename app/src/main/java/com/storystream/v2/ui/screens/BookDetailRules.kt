package com.storystream.v2.ui.screens

import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterSummary

/** True if there is stored audio, or generation state, that deleting the audio would clear. */
internal val ChapterSummary.hasAudio: Boolean
    get() = audioSizeBytes > 0 || audioStatus != ChapterAudioStatus.NONE

/** The bookmarked chapter, or the first one if there is no usable bookmark. */
internal fun startChapter(chapters: List<ChapterSummary>, bookmarkChapterId: String?): ChapterSummary? =
    chapters.firstOrNull { it.id == bookmarkChapterId } ?: chapters.minByOrNull { it.orderIndex }

/** True if a chapter before the bookmarked one still has audio. */
internal fun hasFinishedAudio(chapters: List<ChapterSummary>, bookmarkChapterId: String?): Boolean {
    val bookmark = chapters.firstOrNull { it.id == bookmarkChapterId } ?: return false
    return chapters.any { it.orderIndex < bookmark.orderIndex && it.hasAudio }
}
