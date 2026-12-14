package com.storystream.v2.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MiniPlayerStateTest {
    @Test
    fun `is hidden and idle by default`() {
        val state = MiniPlayerState()

        assertFalse(state.visible)
        assertFalse(state.isPlaying)
        assertFalse(state.isBuffering)
        assertEquals(0f, state.clampedProgress, 0f)
    }

    @Test
    fun `progress is clamped to the drawable range`() {
        assertEquals(0f, MiniPlayerState(progress = -0.5f).clampedProgress, 0f)
        assertEquals(0.25f, MiniPlayerState(progress = 0.25f).clampedProgress, 0f)
        assertEquals(1f, MiniPlayerState(progress = 1.5f).clampedProgress, 0f)
        assertEquals(0f, MiniPlayerState(progress = Float.NaN).clampedProgress, 0f)
    }
}
