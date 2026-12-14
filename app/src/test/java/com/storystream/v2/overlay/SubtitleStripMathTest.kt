package com.storystream.v2.overlay

import com.storystream.v2.player.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleStripMathTest {
    private val sentences = listOf("A.", "B.", "C.", "D.", "E.", "F.")

    private fun state(index: Int, playing: Boolean = true, buffering: Boolean = false) = PlaybackState(
        sessionId = "s",
        sentences = sentences,
        currentIndex = index,
        isPlaying = playing,
        isBuffering = buffering,
    )

    private fun translation(progress: Float, leading: Float = 120f, width: Float = 200f, hasNext: Boolean = true) =
        SubtitleStripMath.computeTranslationX(1000f, leading, width, 20f, hasNext, progress)

    @Test
    fun `context holds a window on both sides`() {
        val context = SubtitleStripMath.extractContext(state(3))!!

        assertEquals(listOf("B.", "C."), context.previous)
        assertEquals("D.", context.current)
        assertEquals(listOf("E.", "F."), context.next)
        assertTrue(context.isPlaying)
    }

    @Test
    fun `context is cut off at the ends of the text`() {
        val first = SubtitleStripMath.extractContext(state(0), window = 3)!!
        val last = SubtitleStripMath.extractContext(state(5), window = 1)!!

        assertEquals(emptyList<String>(), first.previous)
        assertEquals(listOf("B.", "C.", "D."), first.next)
        assertEquals(listOf("E."), last.previous)
        assertEquals(emptyList<String>(), last.next)
    }

    @Test
    fun `context is not moving while paused or buffering`() {
        assertFalse(SubtitleStripMath.extractContext(state(1, playing = false))!!.isPlaying)
        assertFalse(SubtitleStripMath.extractContext(state(1, buffering = true))!!.isPlaying)
    }

    @Test
    fun `there is no context without a session or a sentence`() {
        assertNull(SubtitleStripMath.extractContext(PlaybackState()))
        assertNull(SubtitleStripMath.extractContext(state(0).copy(sentences = emptyList())))
        assertNull(SubtitleStripMath.extractContext(state(sentences.size)))
    }

    @Test
    fun `the spoken position stays in the middle`() {
        assertEquals(380f, translation(0f), DELTA)
        assertEquals(270f, translation(0.5f), DELTA)
        assertEquals(160f, translation(1f), DELTA)
    }

    @Test
    fun `without a next sentence the travel ends with the current one`() {
        assertEquals(180f, translation(1f, hasNext = false), DELTA)
    }

    @Test
    fun `progress is clamped`() {
        assertEquals(translation(0f), translation(-2f), DELTA)
        assertEquals(translation(1f), translation(3f), DELTA)
        assertEquals(translation(0f), translation(Float.NaN), DELTA)
    }

    @Test
    fun `the next sentence does not move when it becomes the current one`() {
        val widths = listOf(120f, 200f, 90f)
        // Current is the second sentence, at its end: where does the third one start on screen?
        val before = translation(1f, leading = widths[0] + 20f, width = widths[1])
        val startBefore = before + widths[0] + 20f + widths[1] + 20f
        // The third one is now current, at its beginning.
        val leadingAfter = widths[0] + 20f + widths[1] + 20f
        val after = translation(0f, leading = leadingAfter, width = widths[2], hasNext = false)

        assertEquals(startBefore, after + leadingAfter, DELTA)
        assertEquals(500f, startBefore, DELTA)
    }

    private companion object {
        const val DELTA = 0.001f
    }
}
