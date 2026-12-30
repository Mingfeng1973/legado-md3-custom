package io.legado.app.feature.reader.nativebody

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.legado.app.domain.model.TextProcessStyle
import io.legado.app.feature.reader.ScrollPageDrawCache
import io.legado.app.feature.reader.core.model.ReaderElement
import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderPageWindow
import io.legado.app.feature.reader.core.model.contentClipRect
import io.legado.app.feature.reader.core.selection.ReaderSelection
import io.legado.app.feature.reader.core.selection.mergeSelectionBounds
import io.legado.app.feature.reader.drawScrollPageContent
import io.legado.app.feature.reader.isSearchResult
import kotlin.math.abs

internal data class ReaderNativeBodyPalette(
    val selectionColor: Color,
    val readAloudColor: Color,
    val solidBackground: Color?,
    val castColorArgb: Int,
    val castVariantArgb: Int,
)

/**
 * Native body drawing shell for continuous scroll.
 *
 * The view owns invalidation and the Android View draw pass. Page geometry and feature
 * state are supplied by the reader host; visual elements reuse the existing page draw
 * helpers so the native kernel does not fork typography, decorations or highlight rules.
 * The fixed background and page chrome remain host layers until they move here.
 */
internal class ReaderNativeBodyView(
    context: Context,
    private val drawCache: ScrollPageDrawCache = ScrollPageDrawCache(28),
) : View(context) {
    private var scrollOffsetPx = 0f
    private var pagesProvider: (() -> List<ReaderPage>)? = null
    private var currentPageTopOffsetProvider: (() -> Float)? = null
    private var pageWindowProvider: (() -> ReaderPageWindow?)? = null
    private var activeSelection: ReaderSelection? = null
    private var selectionPreviewStyle: TextProcessStyle? = null
    private var palette: ReaderNativeBodyPalette? = null
    private var imageProvider: (ReaderElement.Image) -> Bitmap? = { null }
    private var gestureHandler: ReaderNativeBodyGestureHandler? = null
    private var chapterRubberBandActiveProvider: () -> Boolean = { false }
    private var chapterRubberBandSnapProvider: () -> ReaderChapterRubberBandSnap? = { null }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setPageLayoutProviders(
        pagesProvider: () -> List<ReaderPage>,
        currentPageTopOffsetProvider: () -> Float,
        pageWindowProvider: () -> ReaderPageWindow?,
    ) {
        this.pagesProvider = pagesProvider
        this.currentPageTopOffsetProvider = currentPageTopOffsetProvider
        this.pageWindowProvider = pageWindowProvider
        invalidate()
    }

    fun setGestureHandler(handler: ReaderNativeBodyGestureHandler?) {
        gestureHandler = handler
        isClickable = handler != null
    }

    /** 只有用户拖动/章边界回弹/跨章滑入期间才启用橡皮筋拉伸，定位跳转不算。 */
    fun setChapterRubberBandActiveProvider(provider: () -> Boolean) {
        chapterRubberBandActiveProvider = provider
        invalidate()
    }

    /**
     * 跨章滑入动画期间，绘制用的窗口已经切到目标章，不能再用新窗口的偏移推算越界量。
     * 这里由宿主提供从真实视觉越界量开始单调衰减的值和章界方向；null 表示按当前拖动偏移计算。
     */
    fun setChapterRubberBandSnapProvider(provider: () -> ReaderChapterRubberBandSnap?) {
        chapterRubberBandSnapProvider = provider
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handler = gestureHandler ?: return super.onTouchEvent(event)
        return handler.onTouchEvent(event, width, height)
    }

    fun setScrollOffset(offsetPx: Float) {
        if (scrollOffsetPx == offsetPx) return
        scrollOffsetPx = offsetPx
        invalidate()
    }

    fun setSelection(selection: ReaderSelection?, previewStyle: TextProcessStyle?) {
        activeSelection = selection
        selectionPreviewStyle = previewStyle
        invalidate()
    }

    fun setPalette(palette: ReaderNativeBodyPalette) {
        this.palette = palette
        invalidate()
    }

    fun setImageProvider(provider: (ReaderElement.Image) -> Bitmap?) {
        imageProvider = provider
        invalidate()
    }

    fun redraw() {
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val currentPalette = palette ?: return
        val viewportHeight = height.toFloat()
        val viewportWidth = width.toFloat()
        val renderPages = pagesProvider?.invoke().orEmpty()
        val currentPageTopOffsetPx = currentPageTopOffsetProvider?.invoke() ?: 0f
        val pageWindow = pageWindowProvider?.invoke()
        val verticalText = pageWindow?.current?.isVerticalText == true ||
            renderPages.firstOrNull()?.isVerticalText == true
        val placements = if (renderPages.isNotEmpty()) {
            if (verticalText) {
                ReaderNativeRenderPlan.horizontalPlacements(
                    renderPages = renderPages,
                    currentPageTopOffsetPx = currentPageTopOffsetPx,
                    scrollOffsetPx = scrollOffsetPx,
                    viewportWidthPx = viewportWidth,
                )
            } else {
                ReaderNativeRenderPlan.placements(
                    renderPages = renderPages,
                    currentPageTopOffsetPx = currentPageTopOffsetPx,
                    scrollOffsetPx = scrollOffsetPx,
                    viewportHeightPx = viewportHeight,
                )
            }
        } else if (verticalText) {
            pageWindow?.let {
                ReaderNativeRenderPlan.horizontalPlacements(
                    renderPages = listOfNotNull(it.previous, it.current, it.next, it.nextPlus),
                    currentPageTopOffsetPx = it.previous?.scrollExtentPx ?: 0f,
                    scrollOffsetPx = scrollOffsetPx,
                    viewportWidthPx = viewportWidth,
                )
            }.orEmpty()
        } else {
            pageWindow?.let {
                ReaderNativeRenderPlan.placements(it, scrollOffsetPx, viewportHeight)
            }.orEmpty()
        }
        if (placements.isEmpty()) return
        val rubberBand = if (verticalText) {
            null
        } else {
            resolveChapterRubberBand(
                window = pageWindow,
                scrollOffsetPx = scrollOffsetPx,
                active = chapterRubberBandActiveProvider(),
                snap = chapterRubberBandSnapProvider(),
            )
        }

        // 竖排滚动：每页是横向堆叠的列带，不做整屏内容区裁剪（裁剪按纵向视口推导）；
        // 元素级可见性改由横向范围过滤，见下方 drawScrollPageContent 的 visibleLeft/Right。
        val clip = if (verticalText) null else pageWindow?.contentClipRect()
        if (clip != null) {
            canvas.save()
            canvas.clipRect(clip.left, clip.top, clip.right, clip.bottom)
        }
        try {
            val direction = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }
            val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
            CanvasDrawScope().draw(
                density,
                direction,
                ComposeCanvas(canvas),
                Size(width.toFloat(), viewportHeight),
            ) {
                for (placement in placements) {
                    val page = placement.page
                    val data = drawCache.ensure(page)
                    val selectedBounds = if (activeSelection != null || page.searchStart != null) {
                        data.textElements
                            .filter {
                                page.isSearchResult(it) ||
                                    activeSelection?.contains(it, page.id.chapterIndex) == true
                            }
                            .map(ReaderElement.Text::bounds)
                            .mergeSelectionBounds()
                    } else {
                        emptyList()
                    }
                    val pageRubberBand = rubberBand?.takeIf { it.appliesTo(page) }
                    val pivotLocalY = pageRubberBand?.let {
                        it.pivotScreenY - placement.topPx
                    } ?: 0f
                    val rubberMargin = if (pageRubberBand != null) {
                        (pageRubberBand.scaleY - 1f) * maxOf(
                            abs(pivotLocalY),
                            abs(pivotLocalY - page.scrollExtentPx),
                        )
                    } else {
                        0f
                    }
                    withTransform({
                        if (verticalText) {
                            // 竖排滚动：placement.topPx 存的是横向平移量
                            translate(placement.topPx, 0f)
                        } else {
                            translate(0f, placement.topPx)
                            if (pageRubberBand != null) {
                                scale(
                                    scaleX = 1f,
                                    scaleY = pageRubberBand.scaleY,
                                    pivot = Offset(0f, pivotLocalY),
                                )
                            }
                        }
                    }) {
                        drawScrollPageContent(
                            page = page,
                            data = data,
                            selection = currentPalette.selectionColor,
                            readAloud = currentPalette.readAloudColor,
                            activeSelection = activeSelection,
                            selectedBounds = selectedBounds,
                            selectionPreviewStyle = selectionPreviewStyle,
                            solidBackground = currentPalette.solidBackground,
                            imageProvider = imageProvider,
                            castColorArgb = currentPalette.castColorArgb,
                            castVariantArgb = currentPalette.castVariantArgb,
                            visibleTopPx = -placement.topPx -
                                ReaderNativeRenderPlan.VISIBLE_MARGIN_PX - rubberMargin,
                            visibleBottomPx = viewportHeight - placement.topPx +
                                ReaderNativeRenderPlan.VISIBLE_MARGIN_PX + rubberMargin,
                            visibleLeftPx = if (verticalText) {
                                -placement.topPx - ReaderNativeRenderPlan.VISIBLE_MARGIN_PX
                            } else Float.NEGATIVE_INFINITY,
                            visibleRightPx = if (verticalText) {
                                viewportWidth - placement.topPx +
                                    ReaderNativeRenderPlan.VISIBLE_MARGIN_PX
                            } else Float.POSITIVE_INFINITY,
                        )
                    }
                }
            }
        } finally {
            if (clip != null) canvas.restore()
        }
    }
}
