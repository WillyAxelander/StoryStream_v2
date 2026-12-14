package com.storystream.v2.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.storystream.v2.domain.cleaning.DiffKind
import com.storystream.v2.domain.cleaning.DiffLine
import com.storystream.v2.domain.cleaning.DiffToken
import com.storystream.v2.domain.cleaning.TextDiffEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class InlineDiffViewTest {

    private val unchanged = SpanStyle(color = Color.Gray)
    private val removed = SpanStyle(color = Color.Red)
    private val added = SpanStyle(color = Color.Green)

    @Test
    fun `filters to the changed lines`() {
        val diff = TextDiffEngine.diff("One.\n12\nTwo.", "One.\nTwo.")

        assertEquals(1, visibleDiffLines(diff, changesOnly = true).size)
        assertEquals(diff.lines, visibleDiffLines(diff, changesOnly = false))
    }

    @Test
    fun `styles each token by its kind`() {
        val line = DiffLine(
            listOf(
                DiffToken("a ", DiffKind.UNCHANGED),
                DiffToken("b", DiffKind.REMOVED),
                DiffToken("c", DiffKind.ADDED),
            ),
            hasChanges = true,
        )

        val text = diffLineText(line, unchanged, removed, added)

        assertEquals("a bc", text.text)
        assertEquals(listOf(unchanged, removed, added), text.spanStyles.map { it.item })
    }

    @Test
    fun `marks a changed blank line`() {
        val line = DiffLine(listOf(DiffToken("", DiffKind.REMOVED)), hasChanges = true)

        assertEquals("↵", diffLineText(line, unchanged, removed, added).text)
    }
}
