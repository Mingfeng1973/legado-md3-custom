package io.legado.app.feature.reader.core.gesture

import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderPageWindow
import io.legado.app.feature.reader.core.model.ReaderRect
import io.legado.app.feature.reader.core.selection.ReaderSelection
import io.legado.app.feature.reader.core.selection.mergeSelectionBounds

data class ReaderPagePlacement(
    val page: ReaderPage,
    val offsetY: Float,
    /** 竖排滚动：页面沿屏幕横向的平移量（占位；横排滚动恒为 0）。 */
    val offsetX: Float = 0f,
    /** 竖排滚动：页面沿屏幕横向堆叠，命中/选区偏移走 X 轴。 */
    val horizontal: Boolean = false,
) {
    fun containsViewportPoint(x: Float, y: Float): Boolean = if (horizontal) {
        x in offsetX..(offsetX + page.scrollExtentPx) &&
            y in 0f..page.heightPx.toFloat()
    } else {
        x in 0f..page.widthPx.toFloat() && y in offsetY..(offsetY + page.scrollExtentPx)
    }

    fun localY(viewportY: Float): Float = if (horizontal) viewportY else viewportY - offsetY
}

data class ReaderSelectionVisualBounds(
    val page: ReaderPage,
    val bounds: ReaderRect,
)

/** Single coordinate source for hit testing and selection across the three-page scroll stack. */
class ReaderPageViewportLayout private constructor(
    val placements: List<ReaderPagePlacement>,
) {
    fun pageAt(x: Float, y: Float): ReaderPagePlacement? =
        placements.firstOrNull { it.containsViewportPoint(x, y) }

    fun selectionBounds(selection: ReaderSelection): List<ReaderSelectionVisualBounds> =
        placements.flatMap { placement ->
            selection.bounds(placement.page).mergeSelectionBounds().map { bounds ->
                ReaderSelectionVisualBounds(
                    page = placement.page,
                    bounds = if (placement.horizontal) {
                        bounds.offsetX(placement.offsetX)
                    } else {
                        bounds.offsetY(placement.offsetY)
                    },
                )
            }
        }

    companion object {
        fun paged(window: ReaderPageWindow): ReaderPageViewportLayout =
            ReaderPageViewportLayout(
                listOfNotNull(window.current?.let { ReaderPagePlacement(it, 0f) }),
            )

        fun scroll(window: ReaderPageWindow, scrollOffsetPx: Float): ReaderPageViewportLayout {
            val current = window.current ?: return ReaderPageViewportLayout(emptyList())
            // 竖排（古书）滚动：页面是一根根横向堆叠的列带，顺序仍是"上一页在右、下一页在左"。
            // 滚动视口宽度取当前页内容区（contentBottom - contentTop = 真实屏宽）；
            // 与 ReaderNativeRenderPlan.horizontalPlacements 使用同一套平移公式。
            if (current.isVerticalText) {
                val viewportWidth = (current.contentBottomPx - current.contentTopPx).coerceAtLeast(1f)
                val previous = window.previous
                val next = window.next
                val nextPlus = window.nextPlus
                val base = previous?.scrollExtentPx ?: 0f
                var cumulative = 0f
                val placements = ArrayList<ReaderPagePlacement>(4)
                listOfNotNull(previous, current, next, nextPlus).forEach { page ->
                    val extent = page.scrollExtentPx
                    val leftPx = viewportWidth - (cumulative - base) - extent - scrollOffsetPx
                    placements += ReaderPagePlacement(
                        page = page,
                        offsetY = 0f,
                        offsetX = leftPx,
                        horizontal = true,
                    )
                    cumulative += extent
                }
                return ReaderPageViewportLayout(placements)
            }
            return ReaderPageViewportLayout(
                listOfNotNull(
                    window.previous?.let {
                        ReaderPagePlacement(it, scrollOffsetPx - it.scrollExtentPx)
                    },
                    ReaderPagePlacement(current, scrollOffsetPx),
                    window.next?.let {
                        ReaderPagePlacement(it, scrollOffsetPx + current.scrollExtentPx)
                    },
                    window.next?.let { next ->
                        window.nextPlus?.let { following ->
                            ReaderPagePlacement(
                                following,
                                scrollOffsetPx + current.scrollExtentPx + next.scrollExtentPx,
                            )
                        }
                    },
                ),
            )
        }
    }
}