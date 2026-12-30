package io.legado.app.feature.reader.core.layout

import io.legado.app.feature.reader.core.model.ReaderElement
import io.legado.app.feature.reader.core.model.ReaderRect

/**
 * 竖排（古书）排版转置。
 *
 * 排版阶段把真实屏幕顺时针旋转 90° 当作横排视口使用：排版空间的 x 轴（行内前进方向）
 * 对应真实屏幕从上到下的列方向，排版空间的 y 轴（换行方向）对应真实屏幕从右到左的列推进。
 * 一个排版坐标 (x, y) 映射到真实页面坐标 `(X = W - y, Y = x)`（W = 真实页宽）。
 * 因此排版矩形 `[l, t, r, b]` 转置为 `[W - b, l, W - t, r]`。
 */
internal fun ReaderRect.transposedForVerticalText(pageWidthPx: Float): ReaderRect =
    ReaderRect(
        left = pageWidthPx - this.bottom,
        top = this.left,
        right = pageWidthPx - this.top,
        bottom = this.right,
    )

internal fun transposeElementForVerticalText(
    element: ReaderElement,
    pageWidthPx: Float,
): ReaderElement = when (element) {
    is ReaderElement.Text -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
        baselinePx = pageWidthPx - element.baselinePx,
        glyphOffsetX = 0f,
        backgroundFrameTopPx = 0f,
        backgroundFrameBottomPx = 0f,
        backgroundFrameLeftPx = 0f,
        backgroundFrameRightPx = 0f,
        continuesBackgroundRun = false,
        rubyText = null,
        rubyFontSizePx = 0f,
        rubyBaselinePx = 0f,
        rubyCenterX = 0f,
        rubyGroupId = 0,
    )

    is ReaderElement.Image -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
        touchBounds = element.touchBounds.transposedForVerticalText(pageWidthPx),
    )

    is ReaderElement.Review -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
        baselinePx = pageWidthPx - element.baselinePx,
    )

    is ReaderElement.Action -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
    )

    is ReaderElement.RoleCast -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
    )

    is ReaderElement.BgmScene -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
    )

    is ReaderElement.Spacer -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
    )

    is ReaderElement.ParagraphMarker -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
    )

    is ReaderElement.Rule -> element.copy(
        bounds = element.bounds.transposedForVerticalText(pageWidthPx),
    )
}