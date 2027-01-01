package io.legado.app.feature.reader.nativebody

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.legado.app.feature.reader.core.model.PdfContinuousGeometry
import kotlin.math.roundToInt

internal data class ReaderNativePdfTile(
    val bitmap: Bitmap,
    val pageIndex: Int,
    val region: Rect,
    val widthPx: Float,
)

/**
 * Native draw and raw-touch host for the continuous PDF body.
 *
 * The View deliberately does not own the PDF renderer, page bitmaps or the reader
 * position. The Compose host remains the single owner of those resources; this View
 * only paints the current viewport and forwards MotionEvents into the shared native
 * gesture runtime. Fixed Compose chrome (menus, lock button, HUD) stays above it.
 */
internal class ReaderNativePdfBodyView(context: Context) : View(context) {

    private var layoutProvider: (() -> PdfContinuousGeometry.Layout)? = null
    private var boundsProvider: (() -> Rect)? = null
    private var zoomProvider: (() -> Float)? = null
    private var scrollProvider: (() -> Offset)? = null
    private var cacheWidthProvider: (() -> Float)? = null
    private var pageBitmapProvider: ((Int) -> Bitmap?)? = null
    private var detailTileProvider: (() -> ReaderNativePdfTile?)? = null
    private var gestureHandler: ReaderNativeBodyGestureHandler? = null
    private var backgroundColor = Color.BLACK

    private val pagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val detailPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val placeholderPaint = Paint().apply {
        color = Color.rgb(242, 242, 242)
        style = Paint.Style.FILL
    }
    private val pageDst = RectF()
    private val detailDst = RectF()
    private val tileBounds = RectF()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setBackgroundColor(backgroundColor)
    }

    fun setDrawProviders(
        layoutProvider: () -> PdfContinuousGeometry.Layout,
        boundsProvider: () -> Rect,
        zoomProvider: () -> Float,
        scrollProvider: () -> Offset,
        cacheWidthProvider: () -> Float,
        pageBitmapProvider: (Int) -> Bitmap?,
        detailTileProvider: () -> ReaderNativePdfTile?,
    ) {
        this.layoutProvider = layoutProvider
        this.boundsProvider = boundsProvider
        this.zoomProvider = zoomProvider
        this.scrollProvider = scrollProvider
        this.cacheWidthProvider = cacheWidthProvider
        this.pageBitmapProvider = pageBitmapProvider
        this.detailTileProvider = detailTileProvider
        invalidate()
    }

    fun setGestureHandler(handler: ReaderNativeBodyGestureHandler?) {
        gestureHandler = handler
        isClickable = handler != null
    }

    fun setBodyBackgroundColor(color: Int) {
        if (backgroundColor == color) return
        backgroundColor = color
        setBackgroundColor(color)
        invalidate()
    }

    fun release() {
        gestureHandler = null
        isClickable = false
        layoutProvider = null
        boundsProvider = null
        zoomProvider = null
        scrollProvider = null
        cacheWidthProvider = null
        pageBitmapProvider = null
        detailTileProvider = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handler = gestureHandler ?: return super.onTouchEvent(event)
        return handler.onTouchEvent(event, width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val layout = layoutProvider?.invoke() ?: return
        if (layout.pageCount == 0) return
        val bounds = boundsProvider?.invoke() ?: return
        if (bounds.width <= 0f || bounds.height <= 0f) return
        val zoom = zoomProvider?.invoke() ?: 1f
        val scroll = scrollProvider?.invoke() ?: Offset.Zero
        val cacheWidth = cacheWidthProvider?.invoke() ?: 0f
        // 一帧只求一次内容原点：缩放后每页都重算原点会让绘制开销随可见页数翻倍。
        val origin = PdfContinuousGeometry.contentOriginFor(layout, zoom, scroll, bounds)

        // 细节块的屏幕位置先算出来：既用于最后覆盖绘制，也用于判断基础位图是否还需要画。
        val tile = detailTileProvider?.invoke()?.takeIf {
            !it.bitmap.isRecycled && it.widthPx == bounds.width
        }
        tileBounds.setEmpty()
        if (tile != null) {
            val tilePageRect = PdfContinuousGeometry.pageRectAtOrigin(
                pageIndex = tile.pageIndex,
                layout = layout,
                zoom = zoom,
                origin = origin,
                bounds = bounds,
            )
            if (tilePageRect.width > 0f && tilePageRect.height > 0f) {
                tileBounds.set(
                    tilePageRect.left + tilePageRect.width * tile.region.left,
                    tilePageRect.top + tilePageRect.height * tile.region.top,
                    tilePageRect.left + tilePageRect.width * tile.region.right,
                    tilePageRect.top + tilePageRect.height * tile.region.bottom,
                )
            }
        }

        if (cacheWidth == bounds.width) {
            val visible = PdfContinuousGeometry.visiblePages(
                layout = layout,
                zoom = zoom,
                scroll = scroll,
                bounds = bounds,
                extraPages = 1,
            )
            if (!visible.isEmpty()) {
                for (index in visible) {
                    val rect = PdfContinuousGeometry.pageRectAtOrigin(
                        pageIndex = index,
                        layout = layout,
                        zoom = zoom,
                        origin = origin,
                        bounds = bounds,
                    )
                    if (rect.width <= 0f || rect.height <= 0f) continue
                    if (rect.bottom <= bounds.top || rect.top >= bounds.bottom) continue
                    // 放大后细节块经常完整盖住当前页可见部分。这时再画一遍整页基础
                    // 位图纯属重复填充，横向拖动时这段 overdraw 直接吃掉一帧预算。
                    if (tile != null && index == tile.pageIndex && !tileBounds.isEmpty) {
                        val visibleLeft = maxOf(rect.left, bounds.left)
                        val visibleTop = maxOf(rect.top, bounds.top)
                        val visibleRight = minOf(rect.right, bounds.right)
                        val visibleBottom = minOf(rect.bottom, bounds.bottom)
                        if (tileBounds.left <= visibleLeft && tileBounds.top <= visibleTop &&
                            tileBounds.right >= visibleRight && tileBounds.bottom >= visibleBottom
                        ) {
                            continue
                        }
                    }
                    val left = rect.left.roundToInt()
                    val top = rect.top.roundToInt()
                    val right = rect.right.roundToInt().coerceAtLeast(left + 1)
                    val bottom = rect.bottom.roundToInt().coerceAtLeast(top + 1)
                    pageDst.set(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
                    val bitmap = pageBitmapProvider?.invoke(index)
                    if (bitmap != null && !bitmap.isRecycled) {
                        canvas.drawBitmap(bitmap, null, pageDst, pagePaint)
                    } else {
                        // Keep the known page rectangle opaque while its first preview renders.
                        canvas.drawRect(pageDst, placeholderPaint)
                    }
                }
            }
        }

        if (tile == null || tileBounds.isEmpty) return
        val leftPx = tileBounds.left.roundToInt()
        val topPx = tileBounds.top.roundToInt()
        val rightPx = tileBounds.right.roundToInt().coerceAtLeast(leftPx + 1)
        val bottomPx = tileBounds.bottom.roundToInt().coerceAtLeast(topPx + 1)
        detailDst.set(leftPx.toFloat(), topPx.toFloat(), rightPx.toFloat(), bottomPx.toFloat())
        canvas.drawBitmap(tile.bitmap, null, detailDst, detailPaint)
    }
}
