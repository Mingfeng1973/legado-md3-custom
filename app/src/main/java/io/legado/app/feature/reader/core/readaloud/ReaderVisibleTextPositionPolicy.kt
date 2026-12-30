package io.legado.app.feature.reader.core.readaloud

import io.legado.app.feature.reader.core.gesture.ReaderPageViewportLayout
import io.legado.app.feature.reader.core.model.ReaderElement
import io.legado.app.feature.reader.core.model.ReaderPageWindow

/** A body-text anchor in the chapter coordinate space used by the read-aloud service. */
data class ReaderVisibleTextPosition(
    val chapterIndex: Int,
    val chapterPosition: Int,
)

/**
 * Resolves the first body glyph currently visible in the three-page scroll viewport.
 *
 * Chapter titles are represented by emphasized text and must not become the speech
 * anchor; this keeps the Canvas reader aligned with the legacy reader's body-only
 * read-aloud behavior.
 */
object ReaderVisibleTextPositionPolicy {
    fun firstVisibleBodyText(
        window: ReaderPageWindow,
        scrollOffsetPx: Float,
    ): ReaderVisibleTextPosition? {
        val current = window.current ?: return null
        if (current.isVerticalText) {
            // 竖排滚动：页沿横向平移，可见范围是屏幕 x 轴 [0, 视口宽]；古书阅读顺序从最右列开始。
            val viewportWidth = (current.contentBottomPx - current.contentTopPx)
                .coerceAtLeast(1f)
            return ReaderPageViewportLayout.scroll(window, scrollOffsetPx)
                .placements
                .asSequence()
                .filterNot { it.page.isPlaceholder }
                .flatMap { placement ->
                    placement.page.elements.asSequence()
                        .filterIsInstance<ReaderElement.Text>()
                        .filterNot { it.emphasized }
                        .filter { text ->
                            val left = text.bounds.left + placement.offsetX
                            val right = text.bounds.right + placement.offsetX
                            right > 0f && left < viewportWidth
                        }
                        .map { text ->
                            VisibleText(
                                chapterIndex = placement.page.id.chapterIndex,
                                chapterPosition = text.chapterPosition,
                                topPx = -text.bounds.right - placement.offsetX,
                                leftPx = text.bounds.top,
                            )
                        }
                }
                .minWithOrNull(
                    compareBy<VisibleText> { it.topPx }
                        .thenBy { it.leftPx }
                        .thenBy { it.chapterIndex }
                        .thenBy { it.chapterPosition },
                )
                ?.let { ReaderVisibleTextPosition(it.chapterIndex, it.chapterPosition) }
        }
        val viewportTop = current.contentTopPx
        val viewportBottom = current.contentBottomPx
        return ReaderPageViewportLayout.scroll(window, scrollOffsetPx)
            .placements
            .asSequence()
            .filterNot { it.page.isPlaceholder }
            .flatMap { placement ->
                placement.page.elements.asSequence()
                    .filterIsInstance<ReaderElement.Text>()
                    .filterNot { it.emphasized }
                    .filter { text ->
                        val top = text.bounds.top + placement.offsetY
                        val bottom = text.bounds.bottom + placement.offsetY
                        bottom > viewportTop && top < viewportBottom
                    }
                    .map { text ->
                        VisibleText(
                            chapterIndex = placement.page.id.chapterIndex,
                            chapterPosition = text.chapterPosition,
                            topPx = text.bounds.top + placement.offsetY,
                            leftPx = text.bounds.left,
                        )
                    }
            }
            .minWithOrNull(
                compareBy<VisibleText> { it.topPx }
                    .thenBy { it.leftPx }
                    .thenBy { it.chapterIndex }
                    .thenBy { it.chapterPosition },
            )
            ?.let { ReaderVisibleTextPosition(it.chapterIndex, it.chapterPosition) }
    }

    /**
     * 翻页模式（覆盖 / 仿真 / 无动画）下的可见正文起点：整页就是可见内容，
     * 取当前页里最靠上、最靠左的第一条正文。标题是 emphasized 文本，与滚动模式同一套排除。
     */
    fun firstBodyTextOfCurrentPage(window: ReaderPageWindow): ReaderVisibleTextPosition? {
        val current = window.current ?: return null
        if (current.isPlaceholder) return null
        return current.elements
            .filterIsInstance<ReaderElement.Text>()
            .filterNot { it.emphasized }
            .minWithOrNull(
                compareBy<ReaderElement.Text> { it.bounds.top }.thenBy { it.bounds.left },
            )
            ?.let { ReaderVisibleTextPosition(current.id.chapterIndex, it.chapterPosition) }
    }

    private data class VisibleText(
        val chapterIndex: Int,
        val chapterPosition: Int,
        val topPx: Float,
        val leftPx: Float,
    )
}
