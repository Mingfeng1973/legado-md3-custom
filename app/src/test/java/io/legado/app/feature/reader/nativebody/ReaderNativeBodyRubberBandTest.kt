package io.legado.app.feature.reader.nativebody

import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderPageId
import io.legado.app.feature.reader.core.model.ReaderPageWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderNativeBodyRubberBandTest {
    @Test
    fun reverseChapterStartIncludesPreviousChapterShortTail() {
        val previousTail = page(chapter = 0, index = 3, extent = 600f)
        val current = page(chapter = 1, index = 0, extent = 2000f)
        val spec = resolveChapterRubberBand(
            window = ReaderPageWindow(previous = previousTail, current = current),
            scrollOffsetPx = 100f,
            active = true,
        )

        assertNotNull(spec)
        spec!!
        assertEquals(1.05f, spec.scaleY, 0.001f)
        assertEquals(100f, spec.pivotScreenY, 0f)
        assertEquals(1, spec.activeChapterIndex)
        assertEquals(previousTail.id, spec.previousChapterLastPageId)
        // 上一章末页与当前章首页都绕章界拉伸，上一章更早的页不参与。
        assertTrue(spec.appliesTo(previousTail))
        assertTrue(spec.appliesTo(current))
        assertFalse(spec.appliesTo(page(chapter = 0, index = 2, extent = 2000f)))
    }

    @Test
    fun chapterEndWithShortTailStretchesPenultimateAndTailTogether() {
        val penultimate = page(chapter = 0, index = 1, extent = 2000f)
        val tail = page(chapter = 0, index = 2, extent = 600f)
        val nextChapter = page(chapter = 1, index = 0, extent = 2000f)
        val window = ReaderPageWindow(
            current = penultimate,
            next = tail,
            nextPlus = nextChapter,
        )
        val spec = resolveChapterRubberBand(
            window = window,
            scrollOffsetPx = -700f, // boundary=-600, visual overscroll=100
            active = true,
        )

        assertNotNull(spec)
        spec!!
        assertEquals(1.05f, spec.scaleY, 0.001f)
        assertEquals(1900f, spec.pivotScreenY, 0f) // 章末边界 = 2000 - 100
        assertEquals(0, spec.activeChapterIndex)
        assertTrue(spec.appliesTo(penultimate))
        assertTrue(spec.appliesTo(tail))
        assertFalse(spec.appliesTo(nextChapter))
    }

    @Test
    fun chapterEndWithFullLastPageKeepsExistingPivot() {
        val last = page(chapter = 0, index = 2, extent = 2000f)
        val nextChapter = page(chapter = 1, index = 0, extent = 2000f)
        val spec = resolveChapterRubberBand(
            window = ReaderPageWindow(current = last, next = nextChapter),
            scrollOffsetPx = -100f,
            active = true,
        )

        assertNotNull(spec)
        spec!!
        assertEquals(1.05f, spec.scaleY, 0.001f)
        assertEquals(1900f, spec.pivotScreenY, 0f)
        assertTrue(spec.appliesTo(last))
        assertFalse(spec.appliesTo(nextChapter))
    }

    @Test
    fun reverseSnapUsesAnimatedOverscrollInsteadOfNewWindowOffset() {
        val penultimate = page(chapter = 0, index = 1, extent = 2000f)
        val shortTail = page(chapter = 0, index = 2, extent = 600f)
        val window = ReaderPageWindow(
            current = penultimate,
            next = shortTail,
        )
        // 反向跨章滑入时新窗口当前是上一章倒数第二页；起始偏移 -2500，章界在 y=100。
        // 若仍用新窗口边界反推会得到 1900 并直接顶到 8%，必须使用动画衰减的 100。
        val spec = resolveChapterRubberBand(
            window = window,
            scrollOffsetPx = -2500f,
            active = true,
            snap = ReaderChapterRubberBandSnap(
                overscrollPx = 100f,
                edge = ReaderChapterRubberBandEdge.END,
            ),
        )

        assertNotNull(spec)
        spec!!
        assertEquals(1.05f, spec.scaleY, 0.001f)
        assertEquals(100f, spec.pivotScreenY, 0f)
        assertTrue(spec.appliesTo(penultimate))
        assertTrue(spec.appliesTo(shortTail))
    }

    @Test
    fun forwardSnapIntoNextChapterStretchesBothSidesOfStartBoundary() {
        val previousChapterTail = page(chapter = 0, index = 2, extent = 2000f)
        val nextChapterFirst = page(chapter = 1, index = 0, extent = 2000f)
        val spec = resolveChapterRubberBand(
            window = ReaderPageWindow(
                previous = previousChapterTail,
                current = nextChapterFirst,
                next = null,
            ),
            scrollOffsetPx = 1900f, // 章界在屏幕下方 100px 处
            active = true,
            snap = ReaderChapterRubberBandSnap(
                overscrollPx = 100f,
                edge = ReaderChapterRubberBandEdge.START,
            ),
        )

        assertNotNull(spec)
        spec!!
        assertEquals(1.05f, spec.scaleY, 0.001f)
        assertEquals(1900f, spec.pivotScreenY, 0f)
        assertEquals(1, spec.activeChapterIndex)
        assertEquals(previousChapterTail.id, spec.previousChapterLastPageId)
        assertTrue(spec.appliesTo(nextChapterFirst))
        assertTrue(spec.appliesTo(previousChapterTail))
        assertFalse(spec.appliesTo(page(chapter = 2, index = 0, extent = 2000f)))
    }

    @Test
    fun placeholderAndInactiveFramesDoNotStretch() {
        val previous = page(chapter = 0, index = 0, extent = 2000f)
        val current = page(chapter = 1, index = 0, extent = 2000f)
        assertNull(
            resolveChapterRubberBand(
                window = ReaderPageWindow(previous = previous, current = current),
                scrollOffsetPx = 100f,
                active = false,
            ),
        )
        assertNull(
            resolveChapterRubberBand(
                window = ReaderPageWindow(
                    previous = previous,
                    current = current.copy(isPlaceholder = true),
                ),
                scrollOffsetPx = 100f,
                active = true,
            ),
        )
    }

    private fun page(chapter: Int, index: Int, extent: Float) = ReaderPage(
        id = ReaderPageId(chapter, index),
        chapterTitle = "",
        text = "",
        widthPx = 1000,
        heightPx = 2000,
        contentTopPx = 0f,
        contentBottomPx = 2000f,
        elements = emptyList(),
        revision = 0L,
        scrollExtentPx = extent,
    )
}
