package com.storystream.v2.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopLevelDestinationTest {
    @Test
    fun `tab routes resolve to their tab`() {
        TopLevelDestination.entries.forEach { tab ->
            assertEquals(tab, TopLevelDestination.fromRoute(tab.route))
        }
    }

    @Test
    fun `non-tab routes resolve to nothing so the tab chrome is hidden`() {
        assertNull(TopLevelDestination.fromRoute("settings"))
        assertNull(TopLevelDestination.fromRoute(null))
    }
}
