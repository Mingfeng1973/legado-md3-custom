package io.legado.app.ui.book.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadMenuActionDefsTest {

    @Test
    fun orientationToggleAlternatesBetweenPortraitAndLandscape() {
        assertEquals("1", toggledScreenOrientationValue(isLandscape = true))
        assertEquals("2", toggledScreenOrientationValue(isLandscape = false))
    }

    @Test
    fun orientationToggleIsRegisteredInSharedButtonPool() {
        assertTrue("toggle_screen_orientation" in ReadBookButtonIds)
    }

    @Test
    fun flingTuningButtonIsRegisteredInSharedButtonPool() {
        assertTrue("toggle_fling_tuning" in ReadBookButtonIds)
    }
}
