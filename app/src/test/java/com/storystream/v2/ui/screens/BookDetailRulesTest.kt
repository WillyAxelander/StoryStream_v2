package com.storystream.v2.ui.screens

import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailRulesTest {

    private fun chapter(order: Int, bytes: Long = 0L, status: ChapterAudioStatus = ChapterAudioStatus.NONE) =
        ChapterSummary(
            id = "c$order",
            bookId = "b",
            orderIndex = order,
            title = "Chapter ${order + 1}",
            audioStatus = status,
            sentenceCount = 1,
            audioSentenceCount = 0,
            audioSizeBytes = bytes,
            updatedAt = 0L,
        )

    @Test
    fun `starts at the bookmarked chapter`() {
        assertEquals("c1", startChapter(listOf(chapter(0), chapter(1)), "c1")?.id)
    }

    @Test
    fun `starts at the first chapter without a usable bookmark`() {
        val chapters = listOf(chapter(0), chapter(1))

        assertEquals("c0", startChapter(chapters, null)?.id)
        assertEquals("c0", startChapter(chapters, "gone")?.id)
        assertNull(startChapter(emptyList(), "c0"))
    }

    @Test
    fun `finds audio only before the bookmark`() {
        val chapters = listOf(chapter(0), chapter(1, bytes = 10), chapter(2, bytes = 10))

        assertFalse(hasFinishedAudio(chapters, null))
        assertFalse(hasFinishedAudio(chapters, "c1"))
        assertTrue(hasFinishedAudio(chapters, "c2"))
    }

    @Test
    fun `counts unfinished generation as audio to clear`() {
        val chapters = listOf(chapter(0, status = ChapterAudioStatus.ERROR), chapter(1))

        assertTrue(hasFinishedAudio(chapters, "c1"))
    }
}
