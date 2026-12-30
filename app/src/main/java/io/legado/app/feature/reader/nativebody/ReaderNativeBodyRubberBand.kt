package io.legado.app.feature.reader.nativebody

import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderPageId
import io.legado.app.feature.reader.core.model.ReaderPageWindow
import io.legado.app.feature.reader.core.scroll.ReaderChapterBoundaryPolicy
import io.legado.app.feature.reader.readerChapterEndBoundaryOffset

/**
 * 一帧章节边界橡皮筋的几何描述。
 *
 * [pivotScreenY] 是章界（章末页底边 / 章首页顶边）在屏幕坐标系里的 y；
 * [activeChapterIndex] 的整章页都绕这条章界按 [scaleY] 拉伸，这样同章多页相邻时
 * 页间接缝也会跟着一致缩放，不会出现某页被拉长后压住另一页的情况。
 *
 * 反向跨到上一章时，上一章末页在章界上方；把它的 [ReaderPageId] 一并纳入，
 * 短尾页（上一章末页不足一屏）上靠近章末的文字才会和正向一样被拉开行距。
 */
internal data class ReaderChapterRubberBandSpec(
    val scaleY: Float,
    val pivotScreenY: Float,
    val activeChapterIndex: Int,
    val previousChapterLastPageId: ReaderPageId? = null,
) {
    fun appliesTo(page: ReaderPage): Boolean =
        page.id.chapterIndex == activeChapterIndex ||
            page.id == previousChapterLastPageId
}

internal enum class ReaderChapterRubberBandEdge {
    START,
    END,
}

/**
 * 跨章滑入动画的橡皮筋输入：视觉越界量 + 章界在目标窗口的哪一侧。
 *
 * 正向滑入下一章时目标窗口已经落到新章首页，章界在 START；反向滑入上一章时
 * 目标窗口落在上一章末页（或含短尾页的前一页），章界在 END。
 */
internal data class ReaderChapterRubberBandSnap(
    val overscrollPx: Float,
    val edge: ReaderChapterRubberBandEdge,
)

/**
 * 计算当前帧的橡皮筋几何；没有越界或当前是占位页时返回 null。
 *
 * [snap] 用于跨章滑入动画：动画期间窗口已经切到目标章，不能再拿新窗口的
 * scrollOffset 反推越界量，否则短尾页会一释放就跳到 8% 上限。由宿主传入动画开始时
 * 真实的视觉越界量与章界方向，这里只负责按同一套几何规则把拉伸衰减到 1。
 */
internal fun resolveChapterRubberBand(
    window: ReaderPageWindow?,
    scrollOffsetPx: Float,
    active: Boolean,
    snap: ReaderChapterRubberBandSnap? = null,
): ReaderChapterRubberBandSpec? {
    if (!active || window == null) return null
    val current = window.current ?: return null
    if (current.isPlaceholder) return null
    val viewport = (current.contentBottomPx - current.contentTopPx).coerceAtLeast(1f)

    if (snap != null) {
        if (snap.overscrollPx <= 0f) return null
        return when (snap.edge) {
            ReaderChapterRubberBandEdge.START -> chapterStartRubberBand(
                window, current, scrollOffsetPx, snap.overscrollPx, viewport,
            )
            ReaderChapterRubberBandEdge.END -> chapterEndRubberBand(
                window, current, scrollOffsetPx, snap.overscrollPx, viewport,
            )
        }
    }

    val atChapterStart = window.previous == null ||
        window.previous.id.chapterIndex != current.id.chapterIndex
    val endBoundary = readerChapterEndBoundaryOffset(window, current, viewport)
    val endOverscroll = if (!endBoundary.isNaN()) {
        (endBoundary - scrollOffsetPx).coerceAtLeast(0f)
    } else {
        0f
    }
    val startOverscroll = if (atChapterStart) {
        scrollOffsetPx.coerceAtLeast(0f)
    } else {
        0f
    }
    if (endOverscroll <= 0f && startOverscroll <= 0f) return null

    if (endOverscroll >= startOverscroll) {
        return chapterEndRubberBand(window, current, scrollOffsetPx, endOverscroll, viewport)
    }
    return chapterStartRubberBand(window, current, scrollOffsetPx, startOverscroll, viewport)
}

private fun chapterStartRubberBand(
    window: ReaderPageWindow,
    current: ReaderPage,
    scrollOffsetPx: Float,
    overscrollPx: Float,
    viewport: Float,
): ReaderChapterRubberBandSpec {
    val previousLastPage = window.previous?.takeIf {
        !it.isPlaceholder && it.id.chapterIndex != current.id.chapterIndex
    }
    return ReaderChapterRubberBandSpec(
        scaleY = ReaderChapterBoundaryPolicy.rubberBandScale(overscrollPx, viewport),
        // 章首页顶边就是上一章末页底边：章界在 scrollOffsetPx。
        pivotScreenY = scrollOffsetPx,
        activeChapterIndex = current.id.chapterIndex,
        previousChapterLastPageId = previousLastPage?.id,
    )
}

private fun chapterEndRubberBand(
    window: ReaderPageWindow,
    current: ReaderPage,
    scrollOffsetPx: Float,
    overscrollPx: Float,
    viewport: Float,
): ReaderChapterRubberBandSpec? {
    val next = window.next
    val tailPage = next?.takeIf {
        !it.isPlaceholder && it.id.chapterIndex == current.id.chapterIndex
    }
    val activeExtent = current.scrollExtentPx + (tailPage?.scrollExtentPx ?: 0f)
    return ReaderChapterRubberBandSpec(
        scaleY = ReaderChapterBoundaryPolicy.rubberBandScale(overscrollPx, viewport),
        // 当前页顶边在 scrollOffsetPx，向后累加本章剩余页高即章末边界。
        pivotScreenY = scrollOffsetPx + activeExtent,
        activeChapterIndex = current.id.chapterIndex,
    )
}
