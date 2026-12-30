package io.legado.app.feature.reader.nativebody

import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderPageWindow

internal data class ReaderNativePagePlacement(
    val page: ReaderPage,
    val topPx: Float,
)

/**
 * Places a rendered page list at the current vertical scroll offset.
 *
 * Mirrors the stable/long-window draw loop used by the Compose scroll body:
 * the current page is positioned at `scrollOffsetPx`; pages before it are placed
 * above and pages after it below. Only pages touching the viewport are returned.
 */
internal object ReaderNativeRenderPlan {
    const val VISIBLE_MARGIN_PX = 256f

    fun placements(
        renderPages: List<ReaderPage>,
        currentPageTopOffsetPx: Float,
        scrollOffsetPx: Float,
        viewportHeightPx: Float,
    ): List<ReaderNativePagePlacement> {
        if (renderPages.isEmpty() || viewportHeightPx <= 0f) return emptyList()
        val translationY = scrollOffsetPx - currentPageTopOffsetPx
        var stackTopPx = 0f
        val result = ArrayList<ReaderNativePagePlacement>(4)
        for (page in renderPages) {
            val topPx = stackTopPx + translationY
            if (topPx + page.scrollExtentPx > 0f && topPx < viewportHeightPx) {
                result += ReaderNativePagePlacement(page, topPx)
            }
            stackTopPx += page.scrollExtentPx
        }
        return result
    }

    fun placements(
        window: ReaderPageWindow,
        scrollOffsetPx: Float,
        viewportHeightPx: Float,
    ): List<ReaderNativePagePlacement> {
        val pages = listOfNotNull(window.previous, window.current, window.next, window.nextPlus)
        if (pages.isEmpty()) return emptyList()
        return placements(
            renderPages = pages,
            currentPageTopOffsetPx = window.previous?.scrollExtentPx ?: 0f,
            scrollOffsetPx = scrollOffsetPx,
            viewportHeightPx = viewportHeightPx,
        )
    }

    /**
     * 竖排（古书）滚动：页面是一根根横向堆叠的列带（上一页在右、下一页在左）。
     * 平移量写入 [ReaderNativePagePlacement.topPx] 字段，由绘制层按横向消费：
     * `leftPx = 视口宽 - (页起点 - 当前页起点) - 页宽 - scrollOffset`。
     * 与 [io.legado.app.feature.reader.core.gesture.ReaderPageViewportLayout.scroll] 竖排分支保持同一公式。
     */
    fun horizontalPlacements(
        renderPages: List<ReaderPage>,
        currentPageTopOffsetPx: Float,
        scrollOffsetPx: Float,
        viewportWidthPx: Float,
    ): List<ReaderNativePagePlacement> {
        if (renderPages.isEmpty() || viewportWidthPx <= 0f) return emptyList()
        var stackTopPx = 0f
        val result = ArrayList<ReaderNativePagePlacement>(4)
        for (page in renderPages) {
            val extent = page.scrollExtentPx
            val leftPx = viewportWidthPx - (stackTopPx - currentPageTopOffsetPx) -
                extent - scrollOffsetPx
            if (leftPx + extent > 0f && leftPx < viewportWidthPx) {
                result += ReaderNativePagePlacement(page, leftPx)
            }
            stackTopPx += extent
        }
        return result
    }
}
