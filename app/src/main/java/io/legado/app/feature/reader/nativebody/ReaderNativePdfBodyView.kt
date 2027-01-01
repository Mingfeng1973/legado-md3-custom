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

/**
 * 高清瓦片标识：页号 + 该页的网格（列数/行数）+ 块坐标。
 * 网格由缩放决定，缩放一变旧网格的键自然不再命中，块的淘汰交给预算管理。
 */
internal data class ReaderNativePdfTileKey(
    val page: Int,
    val cols: Int,
    val rows: Int,
    val row: Int,
    val col: Int,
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
    private var tileBitmapProvider: ((ReaderNativePdfTileKey) -> Bitmap?)? = null
    private var gestureHandler: ReaderNativeBodyGestureHandler? = null
    private var backgroundColor = Color.BLACK

    private val pagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val placeholderPaint = Paint().apply {
        color = Color.rgb(242, 242, 242)
        style = Paint.Style.FILL
    }
    private val pageDst = RectF()
    private val tileDst = RectF()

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
        tileBitmapProvider: (ReaderNativePdfTileKey) -> Bitmap?,
    ) {
        this.layoutProvider = layoutProvider
        this.boundsProvider = boundsProvider
        this.zoomProvider = zoomProvider
        this.scrollProvider = scrollProvider
        this.cacheWidthProvider = cacheWidthProvider
        this.pageBitmapProvider = pageBitmapProvider
        this.tileBitmapProvider = tileBitmapProvider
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
        tileBitmapProvider = null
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
        if (cacheWidth != bounds.width) return
        // 一帧只求一次内容原点：缩放后每页都重算原点会让绘制开销随可见页数翻倍。
        val origin = PdfContinuousGeometry.contentOriginFor(layout, zoom, scroll, bounds)
        val visible = PdfContinuousGeometry.visiblePages(
            layout = layout,
            zoom = zoom,
            scroll = scroll,
            bounds = bounds,
            extraPages = 1,
        )
        if (visible.isEmpty()) return

        // 第一层：整页基础位图兜底。任何一块高清瓦片还没画好，屏幕上仍是这一页
        // 放大后的模糊版本，不会出现空洞或白块。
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

        // 第二层：高清瓦片，按页坐标固定切块，已画好的块原地叠上去。
        val tiles = tileBitmapProvider ?: return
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
            val grid = PdfContinuousGeometry.tileGrid(rect, bounds)
            val cols = grid.first
            val rows = grid.second
            val visibleLeft = ((maxOf(rect.left, bounds.left) - rect.left) / rect.width)
                .coerceIn(0f, 1f)
            val visibleRight = ((minOf(rect.right, bounds.right) - rect.left) / rect.width)
                .coerceIn(0f, 1f)
            val visibleTop = ((maxOf(rect.top, bounds.top) - rect.top) / rect.height)
                .coerceIn(0f, 1f)
            val visibleBottom = ((minOf(rect.bottom, bounds.bottom) - rect.top) / rect.height)
                .coerceIn(0f, 1f)
            val colFrom = (visibleLeft * cols).toInt().coerceIn(0, cols - 1)
            val colTo = (visibleRight * cols).toInt().coerceIn(0, cols - 1)
            val rowFrom = (visibleTop * rows).toInt().coerceIn(0, rows - 1)
            val rowTo = (visibleBottom * rows).toInt().coerceIn(0, rows - 1)
            for (row in rowFrom..rowTo) {
                for (col in colFrom..colTo) {
                    val bitmap = tiles(ReaderNativePdfTileKey(index, cols, rows, row, col))
                        ?: continue
                    if (bitmap.isRecycled) continue
                    // 边界用同一套比例表达式求值，相邻块共享同一个取整结果，不会出现接缝。
                    val leftPx = (rect.left + rect.width * col / cols).roundToInt()
                    val topPx = (rect.top + rect.height * row / rows).roundToInt()
                    val rightPx = (rect.left + rect.width * (col + 1) / cols).roundToInt()
                        .coerceAtLeast(leftPx + 1)
                    val bottomPx = (rect.top + rect.height * (row + 1) / rows).roundToInt()
                        .coerceAtLeast(topPx + 1)
                    tileDst.set(leftPx.toFloat(), topPx.toFloat(), rightPx.toFloat(), bottomPx.toFloat())
                    canvas.drawBitmap(bitmap, null, tileDst, tilePaint)
                }
            }
        }
    }
}
