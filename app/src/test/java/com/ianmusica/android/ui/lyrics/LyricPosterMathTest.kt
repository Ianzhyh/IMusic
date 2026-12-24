package com.ianmusica.android.ui.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricPosterMathTest {

    @Test
    fun `empty selection adds tapped line`() {
        val result = LyricPosterMath.toggleConsecutiveLine(emptySet(), 5)
        assertEquals(setOf(5), result.indices)
        assertEquals(LyricPosterMath.SelectionUpdateStatus.UPDATED, result.status)
    }

    @Test
    fun `adjacent tap expands up to max 6 consecutive lines`() {
        var set = setOf(2)
        set = LyricPosterMath.toggleConsecutiveLine(set, 3).indices
        set = LyricPosterMath.toggleConsecutiveLine(set, 4).indices
        set = LyricPosterMath.toggleConsecutiveLine(set, 5).indices
        set = LyricPosterMath.toggleConsecutiveLine(set, 6).indices
        set = LyricPosterMath.toggleConsecutiveLine(set, 1).indices
        assertEquals(setOf(1, 2, 3, 4, 5, 6), set)

        val blocked = LyricPosterMath.toggleConsecutiveLine(set, 7)
        assertEquals(setOf(1, 2, 3, 4, 5, 6), blocked.indices)
        assertEquals(LyricPosterMath.SelectionUpdateStatus.MAX_REACHED, blocked.status)
    }

    @Test
    fun `non adjacent tap restarts selection at new line`() {
        val result = LyricPosterMath.toggleConsecutiveLine(setOf(2, 3), 8)
        assertEquals(setOf(8), result.indices)
        assertEquals(LyricPosterMath.SelectionUpdateStatus.UPDATED, result.status)
    }

    @Test
    fun `deselecting boundary shrinks and middle keeps larger contiguous side`() {
        assertEquals(setOf(2, 3), LyricPosterMath.toggleConsecutiveLine(setOf(1, 2, 3), 1).indices)
        assertEquals(setOf(1, 2), LyricPosterMath.toggleConsecutiveLine(setOf(1, 2, 3), 3).indices)
        assertEquals(setOf(3, 4), LyricPosterMath.toggleConsecutiveLine(setOf(1, 2, 3, 4), 2).indices)
        assertEquals(emptySet<Int>(), LyricPosterMath.toggleConsecutiveLine(setOf(4), 4).indices)
    }

    @Test
    fun `fitFontSizeToHeight shrinks overflowing lyrics to strictly fit available height`() {
        val available = 500f
        // Simulate bilingual wrapping where height scales quadratically with font size
        val measure: (Float) -> Float = { fontSize -> fontSize * fontSize * 0.22f }
        val fitted = LyricPosterMath.fitFontSizeToHeight(
            desiredFontSize = 72f,
            minFontSize = 24f,
            availableHeight = available,
            measureHeight = measure,
        )
        assertTrue("Fitted size $fitted should shrink below 72", fitted < 72f)
        assertTrue("Fitted height ${measure(fitted)} must not exceed $available", measure(fitted) <= available)
    }

    @Test
    fun `fitFontSizeToHeight preserves desired size when lyrics already fit`() {
        val fitted = LyricPosterMath.fitFontSizeToHeight(
            desiredFontSize = 64f,
            minFontSize = 24f,
            availableHeight = 800f,
            measureHeight = { it * 6f },
        )
        assertEquals(64f, fitted, 0.001f)
    }

    @Test
    fun `prefersDarkInk switches ink polarity by luminance`() {
        assertTrue(LyricPosterMath.prefersDarkInk(0.95f, 0.90f, 0.85f))
        assertFalse(LyricPosterMath.prefersDarkInk(0.12f, 0.14f, 0.22f))
    }
}
