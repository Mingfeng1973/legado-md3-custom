package io.legado.app.feature.reader.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderProgressTextTest {

    @Test
    fun `whole-book page position replaces chapter-count weighting`() {
        assertEquals(
            "1.0%",
            readerProgressText(
                chapterIndex = 11,
                chapterCount = 14,
                pageIndex = 0,
                pageCount = 1285,
                wholeBookPageIndex = 13,
                wholeBookPageCount = 1300,
            ),
        )
    }

    @Test
    fun `falls back to chapter progress without whole-book pages`() {
        assertEquals(
            "78.6%",
            readerProgressText(
                chapterIndex = 11,
                chapterCount = 14,
                pageIndex = 0,
                pageCount = 1285,
            ),
        )
    }

    @Test
    fun `does not show 100 percent before the final page`() {
        assertEquals(
            "99.9%",
            readerProgressText(
                chapterIndex = 0,
                chapterCount = 14,
                pageIndex = 0,
                pageCount = 100,
                wholeBookPageIndex = 9999,
                wholeBookPageCount = 10000,
            ),
        )
    }

    @Test
    fun `shows 100 percent on the actual final page`() {
        assertEquals(
            "100.0%",
            readerProgressText(
                chapterIndex = 13,
                chapterCount = 14,
                pageIndex = 99,
                pageCount = 100,
                wholeBookPageIndex = 1000,
                wholeBookPageCount = 1000,
            ),
        )
    }
}
