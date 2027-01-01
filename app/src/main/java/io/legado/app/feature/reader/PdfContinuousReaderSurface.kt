package io.legado.app.feature.reader

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.feature.reader.core.gesture.ReaderEdgeBrightness
import io.legado.app.feature.reader.core.gesture.ReaderTapAction
import io.legado.app.feature.reader.core.gesture.ReaderTapActionGrid
import io.legado.app.feature.reader.core.model.FlingTuning
import io.legado.app.feature.reader.core.model.PdfContinuousGeometry
import io.legado.app.feature.reader.core.transition.ReaderAutoPagePolicy
import io.legado.app.feature.reader.core.transition.ReaderTurnDirection
import io.legado.app.feature.reader.nativebody.ReaderNativeBodyGestureHandler
import io.legado.app.feature.reader.nativebody.ReaderNativeGestureRuntime
import io.legado.app.feature.reader.nativebody.ReaderNativePdfBodyView
import io.legado.app.feature.reader.nativebody.ReaderNativePdfBridge
import io.legado.app.feature.reader.nativebody.ReaderNativePdfGestureController
import io.legado.app.feature.reader.nativebody.ReaderNativePdfGestureHost
import io.legado.app.feature.reader.nativebody.ReaderNativePdfTileKey
import io.legado.app.model.localBook.PdfPageRenderer
import io.legado.app.ui.widget.components.text.AppText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val BASE_RENDER_SCALE = 1f
private const val PREVIEW_RENDER_SCALE = 0.5f
private const val QUICK_RENDER_SCALE = 0.25f
private const val QUICK_PREFETCH_EXTRA_PAGES = 2
// 高清瓦片按屏幕 1:1 栅格化：块只有半屏大小，单块栅格化几毫秒，拖动中也能补画。
private const val TILE_RENDER_SCALE = 1f
// 视口外扩这么多（屏幕宽高的比例）一起预渲染，拖动时先命中已有的块。
private const val TILE_PREFETCH_RING = 0.25f
// 瓦片缓存预算：只保留视口附近的块，离开视口最远的先回收。
private const val TILE_CACHE_BUDGET_BYTES = 48L * 1024 * 1024
// 单块像素上限，避免极端放大时超出 GPU 纹理尺寸。
private const val MAX_TILE_PIXELS = 1600
// 补块节流：每画好一块让出这么久，拖动时补画也不会把 IO 线程占满。
private const val TILE_RENDER_PACE_MS = 24L
// Thumbnails are 1/16 of a full page's pixels. Keep a wider ring than the full-page
// cache so a page whose full bitmap was evicted still has something to draw when the
// reader scrolls back up. Without this, normal downward reading pre-renders full pages
// without thumbnails and reverse scrolling hits a blank placeholder.
private const val MAX_PREVIEW_CACHED_PAGES = 48
private const val CACHE_KEEP_RADIUS = 2
private const val PREFETCH_IDLE_DELAY_MS = 48L
// Page callbacks drive host progress persistence and page-window publication. Reporting
// them during a drag or fling makes the host recompose on every page boundary, so wait
// for the gesture/motion to settle before committing the final page.
private const val PAGE_REPORT_SETTLE_MS = 120L
// A host pageIndex change that is not user navigation (menu/TOC/progress) can be a
// transient window while the host re-paginates an adjacent PDF chapter. Require the
// requested page to stay stable before treating it as a jump target.
private const val HOST_ANCHOR_SETTLE_MS = 800L
private const val INITIAL_MEASURE_RADIUS = 2
private const val PAGE_ASPECT_BATCH_SIZE = 16
private const val MIN_BASE_CACHE_BUDGET_BYTES = 32L * 1024 * 1024
private const val MAX_BASE_CACHE_BUDGET_BYTES = 80L * 1024 * 1024
// Geometry shared with the reader's annotation FAB (AnnotationDrawer): it is 32dp
// square at end=12dp, bottom=44dp, and moves just above its panel when it opens.
// The PDF lock button matches that size and sits 8dp above it on the same axis.
private val HorizontalLockButtonSize = 32.dp
private val HorizontalLockButtonEnd = 12.dp
private val HorizontalLockButtonBottom = 84.dp

/**
 * 连续 PDF 阅读宿主。
 *
 * 整份文档按统一页宽纵向堆叠为一列，缩放和横向/纵向滚动共享同一组状态，
 * 跨页没有翻页动画。触摸期间只变换已有位图；页面基础位图和放大后的局部
 * 细节块由 [PdfPageRenderer] 在 IO 线程异步渲染，渲染完成前绝不阻塞手势。
 * 位图绘制与原始触摸由原生 View 承担，本函数只保留 Compose 宿主、缓存调度和浮层。
 *
 * @param pageIndex 宿主阅读位置对应的 PDF 页；外部跳页/进度变化时用于定位。
 * @param onPageChanged 视口中心页变化时回调，用于同步进度和页码。
 */
@Composable
fun PdfContinuousReaderSurface(
    book: Book,
    pageIndex: Int,
    tapActionGrid: ReaderTapActionGrid,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.Black,
    contentPaddingLeft: Int = 0,
    contentPaddingTop: Int = 0,
    contentPaddingRight: Int = 0,
    contentPaddingBottom: Int = 0,
    autoPageActive: Boolean = false,
    autoPagePaused: Boolean = false,
    annotationPanelExpanded: Boolean = false,
    annotationPanelHeight: Dp = 300.dp,
    autoReadSpeedSeconds: Int = 60,
    onAutoPageStop: () -> Unit = {},
    canAutoPageTurn: () -> Boolean = { true },
    externalPageTurns: kotlinx.coroutines.flow.Flow<ReaderTurnDirection>? = null,
    onTapAction: (ReaderTapAction) -> Unit = {},
    onPageChanged: (Int) -> Unit = {},
    onPageBoundary: (ReaderTurnDirection) -> Unit = {},
    onLongPress: (pageIndex: Int, offset: Offset) -> Unit = { _, _ -> },
    onInteraction: () -> Unit = {},
    edgeBrightnessEnabled: Boolean = true,
    onBrightnessStart: () -> Int = { 100 },
    onBrightnessPreview: (Int) -> Unit = {},
    onBrightnessCommit: (Int) -> Unit = {},
    onBrightnessCancel: (Int) -> Unit = {},
) {
    var viewport by remember { mutableStateOf(Size.Zero) }
    var renderer by remember(book.bookUrl) { mutableStateOf<PdfPageRenderer?>(null) }
    var failed by remember(book.bookUrl) { mutableStateOf(false) }
    var pageCount by remember(book.bookUrl) { mutableIntStateOf(0) }
    var aspects by remember(book.bookUrl) { mutableStateOf(FloatArray(0)) }
    var pageSizes by remember(book.bookUrl) { mutableStateOf<Array<PdfPageRenderer.SizeF?>>(emptyArray()) }
    var renderTick by remember(book.bookUrl) { mutableIntStateOf(0) }
    var hasDrawableContent by remember(book.bookUrl) { mutableStateOf(false) }

    val safeBounds = remember(
        viewport,
        contentPaddingLeft,
        contentPaddingTop,
        contentPaddingRight,
        contentPaddingBottom,
    ) {
        PdfContinuousGeometry.contentBounds(
            viewport,
            contentPaddingLeft,
            contentPaddingTop,
            contentPaddingRight,
            contentPaddingBottom,
        )
    }

    // Base bitmaps are sized to this width. When the window width changes (rotation),
    // old bitmaps must not be stretched; they are cleared and re-rendered at the new width.
    var cacheWidthPx by remember(book.bookUrl) { mutableFloatStateOf(0f) }

    val latestTapActionGrid by rememberUpdatedState(tapActionGrid)
    val latestOnTapAction by rememberUpdatedState(onTapAction)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val latestOnInteraction by rememberUpdatedState(onInteraction)
    val latestOnPageChanged by rememberUpdatedState(onPageChanged)
    val latestAutoPageStop by rememberUpdatedState(onAutoPageStop)
    val latestCanAutoPageTurn by rememberUpdatedState(canAutoPageTurn)
    val latestOnPageBoundary by rememberUpdatedState(onPageBoundary)

    // Owned by the composition (main thread). Bitmaps are only added/removed on main; IO
    // returns a finished bitmap and cancellation recycles it instead of mutating the cache.
    val baseCache = remember(book.bookUrl) { mutableMapOf<Int, Bitmap>() }
    // Low-cost, blurred previews for pages outside the full-resolution worker's
    // priority queue. They are replaced by base bitmaps when those arrive.
    val previewCache = remember(book.bookUrl) { mutableMapOf<Int, Bitmap>() }
    var scrollingDirection by remember(book.bookUrl) { mutableIntStateOf(0) }
    var userInteracting by remember(book.bookUrl) { mutableStateOf(false) }
    // Optional horizontal lock for sideways panned PDFs: reading is vertical, so a
    // diagonal swipe must not shift the page left/right. Pinch zoom still works while
    // locked, and unlocking restores ordinary panning.
    var horizontalPanLocked by rememberSaveable(book.bookUrl) { mutableStateOf(false) }
    // The lock button is anchored relative to the annotation FAB rather than to the
    // content padding: when the annotation panel is open, the FAB moves just above
    // its panel and this button moves with it so the panel cannot cover it.
    val lockButtonBottomDp = if (annotationPanelExpanded) {
        annotationPanelHeight + 60.dp
    } else {
        HorizontalLockButtonBottom
    }
    // Pixels for the lock button. The native controller still consults this hit area as
    // a fallback while the Compose lock button above the View normally intercepts first.
    val lockButtonDensity = LocalDensity.current
    val lockButtonSizePx = with(lockButtonDensity) { HorizontalLockButtonSize.toPx() }
    val lockButtonEndPx = with(lockButtonDensity) { HorizontalLockButtonEnd.toPx() }
    val lockButtonBottomPx = with(lockButtonDensity) { lockButtonBottomDp.toPx() }
    val latestLockButtonSizePx = rememberUpdatedState(lockButtonSizePx)
    val latestLockButtonEndPx = rememberUpdatedState(lockButtonEndPx)
    val latestLockButtonBottomPx = rememberUpdatedState(lockButtonBottomPx)
    val nativePdfBridge = remember(book.bookUrl) { ReaderNativePdfBridge() }
    val baseCacheBudgetBytes = remember(book.bookUrl) {
        // Keep enough full-width pages to cover the visible range plus several prefetched
        // pages, without taking a fixed large share of a small device heap.
        (Runtime.getRuntime().maxMemory() / 6L).coerceIn(
            MIN_BASE_CACHE_BUDGET_BYTES,
            MAX_BASE_CACHE_BUDGET_BYTES,
        )
    }
    // 高清瓦片缓存：一页按固定网格切成小块，拖动时已渲染的块原地复用，缺的块异步补齐。
    // 这是"放大后左右滑动发涩"的根因修复：单张跟视口走的细节块会随平移整体漂移，
    // 只能等抬手才重画；瓦片按页坐标固定，平移时画面不会出现移动的清晰/模糊分界。
    val pdfTileCache = remember(book.bookUrl) {
        mutableMapOf<ReaderNativePdfTileKey, Bitmap>()
    }
    // Declared before the measurement/rendering workers and the host-anchor effect so
    // they can consult whether the reader is currently moving.
    val animationScope = rememberCoroutineScope()
    val edgeBrightnessDensity = LocalDensity.current
    val edgeBrightnessWidthPx = with(edgeBrightnessDensity) {
        ReaderEdgeBrightness.EDGE_WIDTH_DP.dp.toPx()
    }
    val edgeBrightnessSlopPx = with(edgeBrightnessDensity) { 20.dp.toPx() }
    val edgeBrightnessHud = remember { mutableStateOf<Int?>(null) }
    val latestEdgeBrightnessEnabled = rememberUpdatedState(edgeBrightnessEnabled)
    val latestEdgeBrightnessWidthPx = rememberUpdatedState(edgeBrightnessWidthPx)
    val latestEdgeBrightnessSlopPx = rememberUpdatedState(edgeBrightnessSlopPx)
    val latestBrightnessStart = rememberUpdatedState(onBrightnessStart)
    val latestBrightnessPreview = rememberUpdatedState(onBrightnessPreview)
    val latestBrightnessCommit = rememberUpdatedState(onBrightnessCommit)
    val latestBrightnessCancel = rememberUpdatedState(onBrightnessCancel)
    val motionJob = remember(book.bookUrl) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // Page sizes measured while the user is moving are applied to the column layout only
    // after motion stops, together with a scroll compensation (see applyPending... below).
    val pendingMeasuredSizes = remember(book.bookUrl) { mutableMapOf<Int, PdfPageRenderer.SizeF>() }

    LaunchedEffect(book.bookUrl) {
        val created = withContext(Dispatchers.IO) {
            runCatching { PdfPageRenderer(book) }.getOrNull()
        }
        if (created == null || !created.isReady) {
            runCatching { created?.close() }
            renderer = null
            failed = true
            return@LaunchedEffect
        }
        renderer = created
        try {
            awaitCancellation()
        } finally {
            renderer = null
            runCatching { created.close() }
        }
    }

    LaunchedEffect(renderer, book.bookUrl) {
        val current = renderer ?: return@LaunchedEffect
        failed = false
        val count = withContext(Dispatchers.IO) {
            runCatching { current.pageCount() }.getOrDefault(0)
        }
        pageCount = count
        if (count <= 0) {
            aspects = FloatArray(0)
            failed = true
            return@LaunchedEffect
        }
        // Large PDFs can have hundreds or thousands of pages. Opening every page just to
        // read its size slows first paint substantially. Start with the requested page and
        // nearby pages, publish that layout immediately, then fill the remaining aspects
        // in bounded batches on the IO dispatcher. Unmeasured pages use the default aspect
        // until their real size is available.
        val measuredSizes = arrayOfNulls<PdfPageRenderer.SizeF>(count)
        val initialAspects = FloatArray(count) {
            PdfContinuousGeometry.DEFAULT_PAGE_ASPECT
        }
        val requested = pageIndex.coerceIn(0, count - 1)
        val initialIndexes = buildList {
            add(requested)
            for (distance in 1..INITIAL_MEASURE_RADIUS) {
                if (requested - distance >= 0) add(requested - distance)
                if (requested + distance < count) add(requested + distance)
            }
        }.distinct()
        val measuredInitial = withContext(Dispatchers.IO) {
            val results = arrayOfNulls<PdfPageRenderer.SizeF>(count)
            initialIndexes.forEach { index ->
                val size = runCatching { current.pageSize(index) }.getOrNull()
                results[index] = size
            }
            results
        }
        val nextSizesAfterInitial = pageSizes.copyOf()
        if (nextSizesAfterInitial.size != count) {
            // First publish: use what we just measured, then background worker fills the rest.
            for (index in initialIndexes) {
                val size = measuredInitial[index]
                measuredSizes[index] = size
                if (size != null && size.width > 0f) {
                    initialAspects[index] = size.height / size.width
                }
            }
            pageSizes = measuredSizes
            aspects = initialAspects
        } else {
            // A render already measured more pages while opening. Do not replace those
            // results with defaults; only add the initial neighborhood.
            val nextAspects = aspects.copyOf()
            for (index in initialIndexes) {
                val size = measuredInitial[index] ?: continue
                if (size.width <= 0f) continue
                nextSizesAfterInitial[index] = size
                nextAspects[index] = size.height / size.width
            }
            pageSizes = nextSizesAfterInitial
            aspects = nextAspects
        }
        // Complete the remaining page aspects in background batches, coalescing updates so
        // each batch invalidates layout once instead of once per page.
        val pendingIndexes = (0 until count).filter { it !in initialIndexes }
        if (pendingIndexes.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                for (batch in pendingIndexes.chunked(PAGE_ASPECT_BATCH_SIZE)) {
                    // Bulk measurement shares the renderer lock with page rendering and its
                    // results reshape the page column. Do not run it while the reader is
                    // dragging or coasting: that both delayed renders and (v55) moved the
                    // visible page several pages because layout changes during motion were
                    // not compensated. Let worker renders and input handling interleave
                    // with bulk measuring while idle.
                    while (userInteracting || motionJob.value?.isActive == true) {
                        delay(48)
                    }
                    delay(16)
                    val batchResults = arrayOfNulls<PdfPageRenderer.SizeF>(count)
                    batch.forEach { index ->
                        batchResults[index] = runCatching { current.pageSize(index) }.getOrNull()
                    }
                    withContext(Dispatchers.Main) {
                        // Store only. The idle watcher (applyPendingMeasuredSizes) merges
                        // into the CURRENT arrays and compensates scroll in one snapshot,
                        // so a batch can neither overwrite the render worker's discoveries
                        // nor reshape the column under an active gesture.
                        batch.forEach { index ->
                            val size = batchResults[index]
                            if (size != null && size.width > 0f && size.height > 0f) {
                                pendingMeasuredSizes[index] = size
                            }
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(book.bookUrl) {
        onDispose {
            baseCache.values.forEach { runCatching { it.recycle() } }
            baseCache.clear()
            previewCache.values.forEach { runCatching { it.recycle() } }
            previewCache.clear()
            clearPdfTiles(pdfTileCache)
        }
    }

    val layout = remember(aspects, safeBounds.width) {
        PdfContinuousGeometry.layout(aspects, safeBounds.width)
    }

    // Hand gestures must not be cancelled by background page-size measurement: the
    // measured aspect batches reorganise the layout several times while a large PDF
    // opens. Reading the latest layout each loop keeps one stable touch/fling coroutine.
    val latestGestureLayout = rememberUpdatedState(layout)
    val latestGestureBounds = rememberUpdatedState(safeBounds)

    var zoom by remember(book.bookUrl) { mutableFloatStateOf(1f) }
    var scroll by remember(book.bookUrl) { mutableStateOf(Offset.Zero) }
    var externalAnchor by remember(book.bookUrl) { mutableStateOf<Int?>(pageIndex.takeIf { it >= 0 }) }
    var lastReportedCenter by remember(book.bookUrl) { mutableIntStateOf(-1) }
    var hasHostPage by remember(book.bookUrl) { mutableStateOf(pageIndex >= 0) }
    var anchorReady by remember(book.bookUrl) { mutableStateOf(false) }
    var pendingHostAnchor by remember(book.bookUrl) { mutableStateOf<Int?>(null) }
    // Pages this canvas reported recently (page -> uptime). The host echoes those pages
    // back on `pageIndex` after a lag; if the user has already scrolled past them, that
    // echo is not a navigation request. Cleared when the menu opens so an explicit
    // jump to a just-visited page still works.
    val recentlyReported = remember(book.bookUrl) { mutableMapOf<Int, Long>() }
    // Aspects reference committed together with a compensated scroll position.
    var precompensatedAspects by remember(book.bookUrl) { mutableStateOf<FloatArray?>(null) }

    // The host position is a one-shot target: center that page top after layout is ready.
    // Our own onPageChanged callbacks update lastReportedCenter first, so they do not re-anchor.
    LaunchedEffect(layout, safeBounds, externalAnchor) {
        val target = externalAnchor ?: return@LaunchedEffect
        if (layout.pageCount <= 0) return@LaunchedEffect
        val safeTarget = target.coerceIn(0, layout.pageCount - 1)
        lastReportedCenter = safeTarget
        recentlyReported.clear()
        // Put the middle of the target page on the reading line. Short pages then sit
        // around the line instead of being pushed off-screen; clamping covers first/last.
        val lineY = safeBounds.top + safeBounds.height * PdfContinuousGeometry.READING_LINE_FRACTION
        val centeredX = PdfContinuousGeometry.maxScroll(zoom, layout, safeBounds).x / 2f
        scroll = PdfContinuousGeometry.scrollForVerticalAnchor(
            anchor = PdfContinuousGeometry.VerticalAnchor(safeTarget, 0.5f),
            screenY = lineY,
            layout = layout,
            zoom = zoom,
            bounds = safeBounds,
            preservedScrollX = centeredX,
        )
        nativePdfBridge.invalidate()
        anchorReady = true
        externalAnchor = null
        renderTick++
    }
    // Clamp asynchronously when zoom changes without subscribing composition to every
    // pinch frame (snapshotFlow observes state outside composition).
    LaunchedEffect(safeBounds, layout) {
        snapshotFlow { zoom }.collect { z ->
            val clamped = PdfContinuousGeometry.clampScroll(scroll, layout, z, safeBounds)
            if (clamped != scroll) {
                scroll = clamped
                nativePdfBridge.invalidate()
            }
        }
    }
    // Also restart when the page layout becomes available. A host may report a real
    // page while aspect measurement is still running; without layout.pageCount the
    // initial anchor effect would never mark the canvas ready and rendering would stall.
    //
    // The host window echoes the canvas's own reported page back (pageIndex prop) and,
    // while a PDF chapter is re-paginated after a boundary crossing, it also publishes
    // transient pages that stream in from the start of the new chapter. Treating those
    // as jump targets yanked the view several pages away (35 -> teens, 95 -> 89) and
    // changed the page the canvas then reported, making the jump stick. Only honour an
    // external target immediately while the reader menu is open (explicit navigation);
    // otherwise require the requested page to be stable and the user to be idle.
    LaunchedEffect(pageIndex, layout.pageCount, autoPagePaused) {
        if (pageIndex < 0) return@LaunchedEffect
        hasHostPage = true
        if (layout.pageCount <= 0) return@LaunchedEffect
        val target = pageIndex.coerceIn(0, layout.pageCount - 1)
        val current = PdfContinuousGeometry.currentPage(layout, zoom, scroll, safeBounds)
        val moving = userInteracting || motionJob.value?.isActive == true
        if (target == lastReportedCenter || target == current) {
            pendingHostAnchor = null
            if (externalAnchor == null) anchorReady = true
            return@LaunchedEffect
        }
        if (autoPagePaused) {
            pendingHostAnchor = null
            recentlyReported.clear()
            externalAnchor = target
            return@LaunchedEffect
        }
        val reportedAt = recentlyReported[target]
        val isEcho = reportedAt != null &&
            android.os.SystemClock.uptimeMillis() - reportedAt <= HOST_ANCHOR_SETTLE_MS * 4
        if (isEcho) {
            // A stale window echoing a page we already showed. Our own current position
            // is newer; do not yank the canvas back to it.
            pendingHostAnchor = null
            return@LaunchedEffect
        }
        if (moving) {
            // The host window lags behind fast scrolling. The user's own scroll position
            // wins while the finger or fling is active; once it settles the canvas
            // reports its own page again.
            pendingHostAnchor = null
            return@LaunchedEffect
        }
        pendingHostAnchor = target
        // Let the host window settle before treating its page as a jump. A gesture
        // cancels pendingHostAnchor when a gesture starts; pageIndex changes restart the effect.
        while (currentCoroutineContext().isActive && pendingHostAnchor == target) {
            delay(HOST_ANCHOR_SETTLE_MS)
            if (pendingHostAnchor != target) break
            val stillIdle = !userInteracting && motionJob.value?.isActive != true
            if (!stillIdle) continue
            val currentNow = PdfContinuousGeometry.currentPage(layout, zoom, scroll, safeBounds)
            if (target != currentNow && target != lastReportedCenter) {
                externalAnchor = target
            }
            pendingHostAnchor = null
        }
        if (pendingHostAnchor == target) pendingHostAnchor = null
    }

    // Rotation / inset changes alter page widths and heights. Preserve the page point at
    // the reading line instead of keeping raw scroll pixels from the old layout.
    var drawnLayout by remember(book.bookUrl) { mutableStateOf<PdfContinuousGeometry.Layout?>(null) }
    var drawnBounds by remember(book.bookUrl) { mutableStateOf<Rect?>(null) }
    // Merge pending page-size measurements into the layout while NOT moving, and move
    // the scroll position in the same snapshot so the page under the reading line does
    // not shift. Applying sizes during a gesture is what made the screen jump several
    // pages (and blank out) when a background measurement batch landed mid-drag.
    fun applyPendingMeasuredSizes() {
        if (pendingMeasuredSizes.isEmpty()) return
        val bounds = latestGestureBounds.value
        val currentLayout = latestGestureLayout.value
        // Rotation / inset changes are handled by the layout/bounds anchor effect.
        if (drawnBounds == null || drawnBounds != bounds) return
        if (externalAnchor != null || currentLayout.pageCount == 0) return
        if (userInteracting || motionJob.value?.isActive == true) return
        val nextSizes = pageSizes.copyOf()
        val nextAspects = aspects.copyOf()
        var changed = false
        pendingMeasuredSizes.forEach { (index, size) ->
            if (index in nextSizes.indices && index in nextAspects.indices &&
                size.width > 0f && size.height > 0f
            ) {
                if (nextSizes[index] == null) nextSizes[index] = size
                val aspect = size.height / size.width
                if (kotlin.math.abs(nextAspects[index] - aspect) > 0.002f) {
                    nextAspects[index] = aspect
                    changed = true
                }
            }
        }
        pendingMeasuredSizes.clear()
        pageSizes = nextSizes
        if (!changed) return
        val newLayout = PdfContinuousGeometry.layout(nextAspects, bounds.width)
        if (newLayout.pageCount != currentLayout.pageCount) return
        val lineY = bounds.top + bounds.height * PdfContinuousGeometry.READING_LINE_FRACTION
        val anchor = PdfContinuousGeometry.verticalAnchorAt(
            lineY, currentLayout, zoom, scroll, bounds,
        ) ?: PdfContinuousGeometry.currentPage(currentLayout, zoom, scroll, bounds)
            ?.let { PdfContinuousGeometry.VerticalAnchor(it, 0.5f) }
        if (anchor != null) {
            scroll = PdfContinuousGeometry.scrollForVerticalAnchor(
                anchor = anchor,
                screenY = lineY,
                layout = newLayout,
                zoom = zoom,
                bounds = bounds,
                preservedScrollX = scroll.x,
            )
            nativePdfBridge.invalidate()
        }
        // Mark this aspects array as already compensated so the layout effect below does
        // not anchor a second time using the updated scroll.
        precompensatedAspects = nextAspects
        aspects = nextAspects
    }
    LaunchedEffect(book.bookUrl) {
        while (currentCoroutineContext().isActive) {
            delay(64)
            applyPendingMeasuredSizes()
        }
    }

    LaunchedEffect(layout, safeBounds) {
        val oldLayout = drawnLayout
        val oldBounds = drawnBounds
        drawnLayout = layout
        drawnBounds = safeBounds
        if (precompensatedAspects === aspects) {
            // Scroll was already compensated in the same snapshot as this aspects array.
            // Still record the drawn layout/bounds so a later change anchors from it.
            precompensatedAspects = null
            renderTick++
            return@LaunchedEffect
        }
        if (oldLayout == null || oldLayout.pageCount == 0 || layout.pageCount == 0) {
            return@LaunchedEffect
        }
        if (oldLayout === layout && oldBounds == safeBounds) return@LaunchedEffect
        if (externalAnchor != null) return@LaunchedEffect
        // A background page-size measurement batch can land while the reader is already
        // dragging or coasting. Every changed height above the viewport shifts the
        // content under the same scroll offset; skipping the compensation while moving
        // (v55) made the canvas jump several pages and flash uncached placeholders in
        // the middle of a fling. Always convert the reading line to the new layout so
        // the visible page point stays put; this only compensates coordinates and
        // neither cancels the gesture nor the fling (motion is cancelled on bounds
        // change above).
        val lineY = safeBounds.top + safeBounds.height * PdfContinuousGeometry.READING_LINE_FRACTION
        val oldLineY = oldBounds?.let { old ->
            old.top + old.height * PdfContinuousGeometry.READING_LINE_FRACTION
        } ?: lineY
        val anchor = if (oldBounds != null) {
            PdfContinuousGeometry.verticalAnchorAt(
                oldLineY, oldLayout, zoom, scroll, oldBounds,
            )
        } else null
        val fallback = PdfContinuousGeometry.currentPage(
            oldLayout, zoom, scroll, oldBounds ?: safeBounds,
        )?.let { PdfContinuousGeometry.VerticalAnchor(it, 0.5f) }
        val target = anchor ?: fallback ?: return@LaunchedEffect
        val centeredX = PdfContinuousGeometry.maxScroll(zoom, layout, safeBounds).x / 2f
        scroll = PdfContinuousGeometry.scrollForVerticalAnchor(
            anchor = target,
            screenY = lineY,
            layout = layout,
            zoom = zoom,
            bounds = safeBounds,
            preservedScrollX = centeredX,
        )
        nativePdfBridge.invalidate()
        renderTick++
    }


    // A changed aspect layout is a background measurement result, not a viewport
    // change. Cancelling the fling here made the screen jump every time a 16-page
    // measurement batch landed. Only a real bounds/rotation change stops motion.
    LaunchedEffect(safeBounds) {
        motionJob.value?.cancel()
    }

    // Fling parameters change from the tuning panel; the native gesture controller reads
    // the latest spec for every new fling instead of capturing the value from composition.
    val tuningDecayMode = FlingTuning.decayMode
    val tuningFriction = FlingTuning.frictionMultiplier
    val tuningThreshold = FlingTuning.absVelocityThreshold
    val exponentialSpec = remember(tuningFriction, tuningThreshold) {
        exponentialDecay<Float>(
            frictionMultiplier = tuningFriction,
            absVelocityThreshold = tuningThreshold,
        )
    }
    val splineSpec = rememberSplineBasedDecay<Float>()
    val pdfFlingDecay: DecayAnimationSpec<Float> = if (
        tuningDecayMode == FlingTuning.DECAY_EXPONENTIAL
    ) {
        exponentialSpec
    } else {
        splineSpec
    }
    val latestPdfFlingDecay = rememberUpdatedState(pdfFlingDecay)

    // The native View owns drawing and raw touch. Compose still owns the document,
    // progress, caches, floating chrome and all reader integration callbacks.
    val pdfGestureController = remember(book.bookUrl) {
        val host = object : ReaderNativePdfGestureHost {
            override val scope: CoroutineScope = animationScope

            override fun currentLayout() = latestGestureLayout.value
            override fun currentBounds() = latestGestureBounds.value
            override fun currentZoom() = zoom
            override fun currentScroll() = scroll
            override fun applyViewport(nextZoom: Float, nextScroll: Offset) {
                zoom = nextZoom
                scroll = nextScroll
                nativePdfBridge.invalidate()
            }

            override fun isHorizontalPanLocked() = horizontalPanLocked
            override fun currentMotionJob() = motionJob.value
            override fun updateMotionJob(job: kotlinx.coroutines.Job?) {
                motionJob.value = job
            }

            override fun decay() = latestPdfFlingDecay.value
            override fun isEdgeBrightnessEnabled() = latestEdgeBrightnessEnabled.value
            override fun edgeBrightnessWidthPx() = latestEdgeBrightnessWidthPx.value
            override fun edgeBrightnessSlopPx() = latestEdgeBrightnessSlopPx.value
            override fun startEdgeBrightness() = latestBrightnessStart.value()
            override fun previewBrightness(value: Int) = latestBrightnessPreview.value(value)
            override fun commitBrightness(value: Int) = latestBrightnessCommit.value(value)
            override fun cancelBrightness(value: Int) = latestBrightnessCancel.value(value)
            override fun setEdgeBrightnessHud(value: Int?) {
                edgeBrightnessHud.value = value
            }
            override fun setScrollingDirection(direction: Int) {
                scrollingDirection = direction
            }

            override fun tapActionGrid() = latestTapActionGrid
            override fun onOtherTapAction(action: ReaderTapAction) {
                latestOnTapAction(action)
            }
            override fun onLongPress(pageIndex: Int, offset: Offset) {
                latestOnLongPress(pageIndex, offset)
            }
            override fun onInteraction() = latestOnInteraction()
            override fun onPageBoundary(direction: ReaderTurnDirection) {
                latestOnPageBoundary(direction)
            }
            override fun onSettled() {
                renderTick++
            }
            override fun setUserInteracting(active: Boolean) {
                userInteracting = active
            }
            override fun onGestureStarted() {
                pendingHostAnchor = null
            }
            override fun isLockButtonHit(x: Float, y: Float, width: Int, height: Int): Boolean {
                val buttonSizePx = latestLockButtonSizePx.value
                val buttonEndPx = latestLockButtonEndPx.value
                val buttonBottomPx = latestLockButtonBottomPx.value
                val buttonRight = width - buttonEndPx
                val buttonLeft = buttonRight - buttonSizePx
                val buttonBottom = height - buttonBottomPx
                val buttonTop = buttonBottom - buttonSizePx
                return x in buttonLeft..buttonRight && y in buttonTop..buttonBottom
            }
        }
        ReaderNativePdfGestureController(host)
    }
    val pdfGestureRuntime = remember(book.bookUrl) { ReaderNativeGestureRuntime() }
    val pdfGestureHandler = remember(book.bookUrl, pdfGestureController, pdfGestureRuntime) {
        ReaderNativeBodyGestureHandler { event, width, height ->
            pdfGestureRuntime.onTouchEvent(
                event = event,
                width = width,
                height = height,
                scope = animationScope,
            ) { downEvent, events, downWidth, downHeight ->
                pdfGestureController.runGesture(
                    downEvent = downEvent,
                    events = events,
                    width = downWidth,
                    height = downHeight,
                )
            }
        }
    }
    DisposableEffect(pdfGestureRuntime, pdfGestureController) {
        onDispose {
            pdfGestureRuntime.cancel()
            pdfGestureController.close()
        }
    }

    LaunchedEffect(externalPageTurns, pdfGestureController) {
        externalPageTurns?.collect { direction ->
            pdfGestureController.turnPage(direction)
        }
    }

    // Automatic page turns follow the host's existing reader policy. While zoomed the page
    // stays still so the enlarged area can be read; the menu can stop auto read at any time.
    // derivedStateOf reads zoom only when the auto-reader loop asks; using
    // rememberUpdatedState here would subscribe composition to every frame.
    val autoZoom = remember { derivedStateOf { zoom } }
    LaunchedEffect(
        autoPageActive,
        autoPagePaused,
        autoReadSpeedSeconds,
        layout,
        safeBounds,
        pdfGestureController,
    ) {
        if (!autoPageActive || autoPagePaused) return@LaunchedEffect
        val duration = ReaderAutoPagePolicy.pageDurationMillis(autoReadSpeedSeconds)
        while (true) {
            delay(duration)
            val current = pdfGestureController.currentPageOrNull() ?: continue
            if (autoZoom.value > 1f + 0.02f) continue
            if (current >= layout.pageCount - 1 || !latestCanAutoPageTurn()) {
                latestAutoPageStop()
                break
            }
            pdfGestureController.smoothScrollToPage(current + 1)
        }
    }

    // Persistent rendering worker. One PDF renderer is shared by every request; the
    // worker must promise forward progress for each selected page. Pages go through
    // two reusable stages: a cheap thumbnail (quickPreviewCache) and a full-resolution
    // base bitmap (baseCache). A page is selected for a stage only if that stage does
    // not already contain it and it is not currently being rendered at that stage.
    val latestLayout = rememberUpdatedState(layout)
    // Do not key this worker on `layout`: background page-size measurement publishes a
    // new aspects array in batches, and a keyed effect would cancel the in-flight PDF
    // render every batch. That repeated cancellation produced periodic blank pages
    // every few pages while the reader was still measuring its sizes. The worker now
    // snapshots the latest layout at each iteration and keeps its progress.
    LaunchedEffect(renderer, safeBounds, anchorReady) {
        val current = renderer ?: return@LaunchedEffect
        if (safeBounds.width <= 0f || safeBounds.height <= 0f) return@LaunchedEffect
        if (cacheWidthPx != safeBounds.width) {
            baseCache.values.forEach { runCatching { it.recycle() } }
            baseCache.clear()
            previewCache.values.forEach { runCatching { it.recycle() } }
            previewCache.clear()
            clearPdfTiles(pdfTileCache)
            cacheWidthPx = safeBounds.width
            hasDrawableContent = false
            nativePdfBridge.invalidate()
        }
        if (!anchorReady) return@LaunchedEffect
        val prefetchExtra = PdfContinuousGeometry.PREFETCH_EXTRA_PAGES
        while (currentCoroutineContext().isActive) {
            val layoutNow = latestLayout.value
            if (layoutNow.pageCount == 0) {
                delay(PREFETCH_IDLE_DELAY_MS)
                continue
            }
            val zoomNow = zoom
            val scrollNow = scroll
            val movingNow = userInteracting || motionJob.value?.isActive == true
            val visibleNow = PdfContinuousGeometry.visiblePages(
                layoutNow, zoomNow, scrollNow, safeBounds,
            )
            // Each candidate is strictly in a state that has no bitmap for the target
            // stage yet. After a render the page is added to that cache, so the next
            // iteration cannot choose it for the same stage again. This is the progress
            // guarantee that the v51 loop violated (it re-selected visible pages whose
            // quick preview already existed while still marking them "unrendered").
            // Candidate order is visible-first and, inside the visible range, prefers the
            // edge the content is entering from. The previous unordered "first visible"
            // scan rendered the leaving edge first while scrolling forward, so pages still
            // entering the viewport waited behind ones already scrolled past.
            val thumbnailCandidate = PdfContinuousGeometry.prefetchCandidates(
                layout = layoutNow,
                zoom = zoomNow,
                scroll = scrollNow,
                bounds = safeBounds,
                cached = baseCache.keys + previewCache.keys,
                extraPages = prefetchExtra,
                direction = scrollingDirection,
            ).firstOrNull()
            val fullCandidate = PdfContinuousGeometry.prefetchCandidates(
                layout = layoutNow,
                zoom = zoomNow,
                scroll = scrollNow,
                bounds = safeBounds,
                cached = baseCache.keys,
                extraPages = prefetchExtra,
                direction = scrollingDirection,
            ).firstOrNull()
            val visibleNeedsThumb = thumbnailCandidate?.takeIf { it in visibleNow }
            val visibleNeedsFull = fullCandidate?.takeIf { it in visibleNow }
            val choice: Pair<Int, Boolean>? = when {
                visibleNeedsThumb != null -> visibleNeedsThumb to false
                // While the finger or fling is moving, keep the single worker on cheap
                // thumbnails. A long full-page render at that moment left every page
                // entering the viewport blank until it finished. Full pages are filled
                // right after the motion settles.
                movingNow -> thumbnailCandidate?.let { it to false }
                visibleNeedsFull != null -> visibleNeedsFull to true
                fullCandidate != null -> fullCandidate to true
                else -> null
            }
            if (choice == null) {
                if (movingNow) {
                    delay(PREFETCH_IDLE_DELAY_MS)
                    continue
                }
                // Every page in the window has a full bitmap. Wait for the visible range
                // (or a layout/zoom change) rather than spinning on the current state.
                snapshotFlow {
                    val window = PdfContinuousGeometry.visiblePages(
                        layoutNow, zoom, scroll, safeBounds, extraPages = prefetchExtra,
                    )
                    if (window.any { it !in baseCache }) window else null
                }.filterNotNull().first()
                continue
            }
            val (index, targetFull) = choice
            val storedSize = pageSizes.getOrNull(index)?.takeIf {
                it.width > 0f && it.height > 0f
            }
            val size = storedSize ?: withContext(Dispatchers.IO) {
                runCatching { current.pageSize(index) }.getOrNull()
            }
            if (size == null || size.width <= 0f || size.height <= 0f) {
                failed = true
                delay(500)
                continue
            }
            if (storedSize == null) {
                val updatedSizes = pageSizes.copyOf()
                if (index in updatedSizes.indices) {
                    updatedSizes[index] = size
                    pageSizes = updatedSizes
                    // Defer the aspect/layout update to the idle watcher; changing page
                    // heights in the middle of a gesture shifted the visible pages.
                    pendingMeasuredSizes[index] = size
                }
                continue
            }
            val renderScale = if (targetFull) BASE_RENDER_SCALE else QUICK_RENDER_SCALE
            val pageWidth = (safeBounds.width * renderScale).roundToInt().coerceAtLeast(1)
            val pageHeight = (size.height / size.width * pageWidth).roundToInt().coerceAtLeast(1)
            val bitmap = renderRegionSafely(
                renderer = current,
                pageIndex = index,
                region = RectF(0f, 0f, size.width, size.height),
                outWidth = pageWidth,
                outHeight = pageHeight,
            )
            if (bitmap == null) {
                failed = true
                delay(500)
                continue
            }
            if (bitmap.isRecycled) continue
            failed = false
            if (targetFull) {
                baseCache.remove(index)?.let { runCatching { it.recycle() } }
                baseCache[index] = bitmap
                hasDrawableContent = true
                // Keep the low-resolution copy of this page. Full-page bitmaps are
                // evicted as the reader moves on; the thumbnail is the replay buffer
                // for scrolling back. Pages that were full-prefetched before ever
                // being visible have no thumbnail yet, so make one from the full
                // bitmap (1/4 width, cheap) before the full page can be evicted.
                if (index !in previewCache) {
                    val thumbWidth = (safeBounds.width * QUICK_RENDER_SCALE)
                        .roundToInt().coerceAtLeast(1)
                    val thumbHeight = (size.height / size.width * thumbWidth)
                        .roundToInt().coerceAtLeast(1)
                    runCatching {
                        Bitmap.createScaledBitmap(bitmap, thumbWidth, thumbHeight, true)
                    }.getOrNull()
                        ?.takeIf { it !== bitmap && !it.isRecycled }
                        ?.let { previewCache[index] = it }
                }
                val visibleAfter = PdfContinuousGeometry.visiblePages(
                    layoutNow, zoom, scroll, safeBounds,
                )
                val focus = PdfContinuousGeometry.currentPage(
                    layoutNow, zoom, scroll, safeBounds,
                ) ?: visibleAfter.firstOrNull() ?: index
                val halo = (visibleAfter.first - CACHE_KEEP_RADIUS)..
                    (visibleAfter.last + CACHE_KEEP_RADIUS)
                // Never evict the just-rendered page in the same iteration: that would
                // make the next loop choose it again and defeat the progress guarantee.
                val protectedPages = halo.expandToInclude(index)
                trimBaseCache(
                    cache = baseCache,
                    visible = protectedPages,
                    focus = focus,
                    budgetBytes = baseCacheBudgetBytes,
                )
            } else {
                previewCache.remove(index)?.let { runCatching { it.recycle() } }
                previewCache[index] = bitmap
                hasDrawableContent = true
            }
            if (previewCache.size > MAX_PREVIEW_CACHED_PAGES) {
                // Read the CURRENT layout/scroll after the render. The earlier snapshot
                // was taken before a possibly slow render; if the user had scrolled in
                // the meantime it protected pages that were already gone and recycled a
                // thumbnail that had just entered the viewport, causing a blank flash.
                val evictLayout = latestLayout.value
                val evictVisible = PdfContinuousGeometry.visiblePages(
                    evictLayout, zoom, scroll, safeBounds,
                )
                val evictFocus = PdfContinuousGeometry.currentPage(
                    evictLayout, zoom, scroll, safeBounds,
                ) ?: index
                val protectedRange = evictVisible.takeIf { !it.isEmpty() }?.let {
                    (it.first - CACHE_KEEP_RADIUS).coerceAtLeast(0)..
                        (it.last + CACHE_KEEP_RADIUS).coerceAtMost(evictLayout.pageCount - 1)
                } ?: IntRange.EMPTY
                val victim = previewCache.keys
                    .filter { it !in protectedRange && it != index }
                    .sortedByDescending { kotlin.math.abs(it - evictFocus) }
                    .firstOrNull()
                if (victim != null) {
                    previewCache.remove(victim)?.let { runCatching { it.recycle() } }
                }
            }
            nativePdfBridge.invalidate()
        }
    }

    // 高清瓦片调度：常驻协程，按"离视口中心最近优先"补画缺少的块。块只有半屏大小，
    // 单块栅格化几毫秒，所以拖动中也允许补画——已画好的块不重新渲染，画面不会跳动；
    // 新露出的区域最多晚一两帧变清晰，始终有整页基础位图兜底。
    // 不把 layout 放进 key：页面尺寸后台测量期间 layout 会成批重建，带上它会不停
    // 打断正在栅格化的块。循环里每次都读 latestLayout.value 即可。
    LaunchedEffect(renderer, safeBounds, anchorReady) {
        val current = renderer ?: return@LaunchedEffect
        if (safeBounds.width <= 0f || safeBounds.height <= 0f) return@LaunchedEffect
        if (!anchorReady) return@LaunchedEffect
        while (currentCoroutineContext().isActive) {
            val layoutNow = latestLayout.value
            if (layoutNow.pageCount == 0) {
                delay(PREFETCH_IDLE_DELAY_MS)
                continue
            }
            val zoomNow = zoom
            if (zoomNow <= PdfContinuousGeometry.MIN_ZOOM + 0.01f) {
                if (pdfTileCache.isNotEmpty()) {
                    clearPdfTiles(pdfTileCache)
                    nativePdfBridge.invalidate()
                }
                snapshotFlow { zoom }.first { it > PdfContinuousGeometry.MIN_ZOOM + 0.01f }
                continue
            }
            val scrollNow = scroll
            val rendered = renderNextPdfTile(
                renderer = current,
                layout = layoutNow,
                zoom = zoomNow,
                scroll = scrollNow,
                bounds = safeBounds,
                cache = pdfTileCache,
                pageSizes = pageSizes,
                // 缓存接近预算上限时只补视口内的块，避免"补了又被回收"的空转。
                allowPrefetch = pdfTileBytes(pdfTileCache) <
                    TILE_CACHE_BUDGET_BYTES * 8 / 10,
            )
            if (rendered) {
                nativePdfBridge.invalidate()
                trimPdfTiles(
                    cache = pdfTileCache,
                    layout = layoutNow,
                    zoom = zoomNow,
                    scroll = scrollNow,
                    bounds = safeBounds,
                )
                // 拖动中也要补块，但别把 IO 线程占满：每画好一块让出一点时间。
                delay(TILE_RENDER_PACE_MS)
                continue
            }
            // 视口范围内的块都齐了：等视口、缩放、页面尺寸或页数变化，不做空转。
            // 页面尺寸必须算进等待条件：刚打开文档就双击放大时，页宽还没测出来，
            // 只在视口变化时才唤醒会让瓦片一直不出现。
            val sizesNow = pageSizes
            val pageCountNow = layoutNow.pageCount
            snapshotFlow { Triple(zoom, scroll, pageSizes) }
                .first {
                    it.first != zoomNow || it.second != scrollNow ||
                        it.third !== sizesNow || latestLayout.value.pageCount != pageCountNow
                }
        }
    }

    // 观察"阅读线下的当前页"必须在副作用里做，绝不能写成
    // `val currentPage by derivedStateOf { ... }` + `LaunchedEffect(currentPage)`：
    // 后者把 currentPage 当作组合 key 读取，页面交界每经过一次阅读线（0.25 高度）
    // 就会让整个阅读面重组一次，恰好落在滚动帧里，就是"交界处卡一下"。
    // snapshotFlow 在组合外观察，并且只在手指/惯性都停稳后才把最终页交给宿主：
    // 宿主收到 onPageChanged 会提交进度并发布页窗口（整屏重组），若在拖动中按
    // 120ms 去抖上报，慢速跨页仍会每一页触发一次宿主重组，正是跨页卡顿的来源。
    LaunchedEffect(layout, safeBounds) {
        snapshotFlow {
            // 读 renderTick：onSettled() 会自增它，保证惯性/动画结束那一刻重新求值。
            renderTick
            if (!hasHostPage || !anchorReady || userInteracting ||
                motionJob.value?.isActive == true
            ) {
                null
            } else {
                PdfContinuousGeometry.currentPage(layout, zoom, scroll, safeBounds)
            }
        }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { page ->
                if (page == lastReportedCenter) return@collect
                // 手势可能在上一次快照之后立刻重新开始；再确认一次停稳和最终页一致
                // 才上报，避免把中途掠过的页写进宿主窗口。
                delay(PAGE_REPORT_SETTLE_MS)
                if (!hasHostPage || !anchorReady || userInteracting ||
                    motionJob.value?.isActive == true
                ) {
                    return@collect
                }
                val settledPage = PdfContinuousGeometry.currentPage(
                    layout, zoom, scroll, safeBounds,
                ) ?: return@collect
                if (settledPage != page || page == lastReportedCenter) return@collect
                lastReportedCenter = page
                val nowMs = android.os.SystemClock.uptimeMillis()
                recentlyReported[page] = nowMs
                if (recentlyReported.size > 64) {
                    val cutoff = nowMs - HOST_ANCHOR_SETTLE_MS * 4
                    val iterator = recentlyReported.entries.iterator()
                    while (iterator.hasNext()) {
                        if (iterator.next().value < cutoff) iterator.remove()
                    }
                    while (recentlyReported.size > 64) {
                        val oldest = recentlyReported.minByOrNull { it.value }?.key ?: break
                        recentlyReported.remove(oldest)
                    }
                }
                latestOnPageChanged(page)
            }
    }

    val surfaceDescription = stringResource(R.string.pdf_zoom_hint)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .clipToBounds()
            .onSizeChanged { viewport = Size(it.width.toFloat(), it.height.toFloat()) }
            .semantics { contentDescription = surfaceDescription }
    ) {
        key(book.bookUrl) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    ReaderNativePdfBodyView(context).also { view ->
                        nativePdfBridge.attach(view)
                    }
                },
                update = { view ->
                    view.setBodyBackgroundColor(backgroundColor.toArgb())
                    view.setDrawProviders(
                        layoutProvider = { latestGestureLayout.value },
                        boundsProvider = { latestGestureBounds.value },
                        zoomProvider = { zoom },
                        scrollProvider = { scroll },
                        cacheWidthProvider = { cacheWidthPx },
                        pageBitmapProvider = { index ->
                            baseCache[index] ?: previewCache[index]
                        },
                        tileBitmapProvider = { key -> pdfTileCache[key] },
                    )
                    view.setGestureHandler(pdfGestureHandler)
                },
                onRelease = { view ->
                    view.release()
                    nativePdfBridge.detach(view)
                    pdfGestureRuntime.cancel()
                },
            )
        }
        if (failed && !hasDrawableContent) {
            AppText(
                text = stringResource(R.string.pdf_zoom_failed),
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (!failed && !hasDrawableContent) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
        ReaderEdgeBrightnessHud(
            value = edgeBrightnessHud,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 96.dp),
        )
        // PDF-only floating control, centered above the annotation FAB. It is a
        // sibling of the native PDF View, so taps on it never become page drags/turns.
        // It follows the FAB upward when the annotation panel opens (the panel is
        // drawn above this surface and must not cover the lock button). The state is
        // saveable per book, so rotation keeps the chosen lock.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = HorizontalLockButtonEnd,
                    bottom = lockButtonBottomDp,
                )
                .size(HorizontalLockButtonSize)
                .background(
                    // Match the annotation FAB's translucent look instead of a solid dark disk.
                    color = Color(0x99222222),
                    shape = CircleShape,
                )
                .border(
                    width = if (horizontalPanLocked) 1.5.dp else 0.5.dp,
                    color = if (horizontalPanLocked) Color(0xFFFFC857) else Color(0x66FFFFFF),
                    shape = CircleShape,
                )
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (horizontalPanLocked) "允许左右滑动" else "锁定左右滑动",
                ) {
                    horizontalPanLocked = !horizontalPanLocked
                }
                .semantics {
                    contentDescription = if (horizontalPanLocked) "允许左右滑动" else "锁定左右滑动"
                },
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (horizontalPanLocked) {
                        Icons.Filled.Lock
                    } else {
                        Icons.Filled.SwapHoriz
                    },
                    contentDescription = null,
                    tint = if (horizontalPanLocked) {
                        Color(0xE6FFC857)
                    } else {
                        Color(0xE6FFFFFF)
                    },
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

private fun IntRange.expandToInclude(value: Int): IntRange =
    minOf(first, value)..maxOf(last, value)


/**
 * Recycle pages farthest from the current reading focus when the base bitmap cache grows
 * past its byte budget. Currently visible pages are protected so the screen never loses
 * a page that is on screen merely to make room for a distant prefetch.
 */
private fun trimBaseCache(
    cache: MutableMap<Int, Bitmap>,
    visible: IntRange,
    focus: Int,
    budgetBytes: Long,
) {
    var totalBytes = cache.values.sumOf { bitmap ->
        if (bitmap.isRecycled) 0L else bitmap.allocationByteCount.toLong()
    }
    if (totalBytes <= budgetBytes) return
    val victims = cache.keys
        .filter { it !in visible }
        .sortedByDescending { kotlin.math.abs(it - focus) }
    for (key in victims) {
        if (totalBytes <= budgetBytes) break
        val bitmap = cache.remove(key) ?: continue
        totalBytes -= if (bitmap.isRecycled) 0L else bitmap.allocationByteCount.toLong()
        runCatching { bitmap.recycle() }
    }
}

private fun pdfTileBytes(cache: Map<ReaderNativePdfTileKey, Bitmap>): Long =
    cache.values.sumOf { if (it.isRecycled) 0L else it.allocationByteCount.toLong() }

private fun clearPdfTiles(cache: MutableMap<ReaderNativePdfTileKey, Bitmap>) {
    cache.values.forEach { runCatching { it.recycle() } }
    cache.clear()
}

/**
 * 挑一块"离视口中心最近、还没渲染"的高清瓦片并栅格化，返回 true 表示画好了一块。
 * 网格由 [PdfContinuousGeometry.tileGrid] 统一给出，绘制侧调用同一函数，键必然对得上。
 */
private suspend fun renderNextPdfTile(
    renderer: PdfPageRenderer,
    layout: PdfContinuousGeometry.Layout,
    zoom: Float,
    scroll: Offset,
    bounds: Rect,
    cache: MutableMap<ReaderNativePdfTileKey, Bitmap>,
    pageSizes: Array<PdfPageRenderer.SizeF?>,
    allowPrefetch: Boolean,
): Boolean {
    val pages = PdfContinuousGeometry.visiblePages(layout, zoom, scroll, bounds, extraPages = 1)
    if (pages.isEmpty()) return false
    val ringX = if (allowPrefetch) bounds.width * TILE_PREFETCH_RING else 0f
    val ringY = if (allowPrefetch) bounds.height * TILE_PREFETCH_RING else 0f
    val prefetchLeft = bounds.left - ringX
    val prefetchTop = bounds.top - ringY
    val prefetchRight = bounds.right + ringX
    val prefetchBottom = bounds.bottom + ringY
    val centerX = bounds.left + bounds.width / 2f
    val centerY = bounds.top + bounds.height / 2f
    var bestKey: ReaderNativePdfTileKey? = null
    var bestRegion = RectF()
    var bestOutWidth = 0
    var bestOutHeight = 0
    var bestScore = Float.MAX_VALUE
    for (index in pages) {
        val size = pageSizes.getOrNull(index) ?: continue
        if (size.width <= 0f || size.height <= 0f) continue
        val pageRect = PdfContinuousGeometry.pageScreenRect(index, layout, zoom, scroll, bounds)
        if (pageRect.width <= 0f || pageRect.height <= 0f) continue
        val grid = PdfContinuousGeometry.tileGrid(pageRect, bounds)
        val cols = grid.first
        val rows = grid.second
        val cellWidth = pageRect.width / cols
        val cellHeight = pageRect.height / rows
        for (row in 0 until rows) {
            val cellTop = pageRect.top + cellHeight * row
            if (cellTop + cellHeight <= prefetchTop || cellTop >= prefetchBottom) continue
            for (col in 0 until cols) {
                val cellLeft = pageRect.left + cellWidth * col
                if (cellLeft + cellWidth <= prefetchLeft || cellLeft >= prefetchRight) continue
                val key = ReaderNativePdfTileKey(index, cols, rows, row, col)
                val cached = cache[key]
                if (cached != null && !cached.isRecycled) continue
                val score = kotlin.math.abs(cellLeft + cellWidth / 2f - centerX) +
                    kotlin.math.abs(cellTop + cellHeight / 2f - centerY)
                if (score >= bestScore) continue
                bestScore = score
                bestKey = key
                bestRegion = RectF(
                    col * size.width / cols,
                    row * size.height / rows,
                    (col + 1) * size.width / cols,
                    (row + 1) * size.height / rows,
                )
                bestOutWidth = (cellWidth * TILE_RENDER_SCALE).roundToInt()
                    .coerceIn(1, MAX_TILE_PIXELS)
                bestOutHeight = (cellHeight * TILE_RENDER_SCALE).roundToInt()
                    .coerceIn(1, MAX_TILE_PIXELS)
            }
        }
    }
    val key = bestKey ?: return false
    val bitmap = renderRegionSafely(
        renderer = renderer,
        pageIndex = key.page,
        region = bestRegion,
        outWidth = bestOutWidth,
        outHeight = bestOutHeight,
    ) ?: return false
    cache[key] = bitmap
    return true
}

/** 瓦片缓存超预算时，先回收视口之外、离当前页最远的块。 */
private fun trimPdfTiles(
    cache: MutableMap<ReaderNativePdfTileKey, Bitmap>,
    layout: PdfContinuousGeometry.Layout,
    zoom: Float,
    scroll: Offset,
    bounds: Rect,
) {
    var totalBytes = pdfTileBytes(cache)
    if (cache.isEmpty()) return
    // 缩放后网格变了，旧块按新网格的键再也命中不了，先精准回收，别占着预算。
    val stale = cache.keys.filter { key ->
        val pageRect = PdfContinuousGeometry.pageScreenRect(key.page, layout, zoom, scroll, bounds)
        val grid = PdfContinuousGeometry.tileGrid(pageRect, bounds)
        key.cols != grid.first || key.rows != grid.second
    }
    for (key in stale) {
        val bitmap = cache.remove(key) ?: continue
        totalBytes -= if (bitmap.isRecycled) 0L else bitmap.allocationByteCount.toLong()
        runCatching { bitmap.recycle() }
    }
    if (totalBytes <= TILE_CACHE_BUDGET_BYTES) return
    val focus = PdfContinuousGeometry.centerPage(layout, zoom, scroll, bounds) ?: 0
    // 只保护真正落在视口里的块；预取圈里用不上的块在超预算时可以被回收，
    // 极端放大下视口本身只占 2×2 块，内存不会无上限增长。
    val victims = cache.keys
        .filter { key ->
            val pageRect = PdfContinuousGeometry.pageScreenRect(
                key.page, layout, zoom, scroll, bounds,
            )
            if (pageRect.width <= 0f || pageRect.height <= 0f) return@filter true
            val cellLeft = pageRect.left + pageRect.width * key.col / key.cols
            val cellTop = pageRect.top + pageRect.height * key.row / key.rows
            val cellRight = pageRect.left + pageRect.width * (key.col + 1) / key.cols
            val cellBottom = pageRect.top + pageRect.height * (key.row + 1) / key.rows
            !(cellLeft < bounds.right && cellRight > bounds.left &&
                cellTop < bounds.bottom && cellBottom > bounds.top)
        }
        .sortedByDescending { kotlin.math.abs(it.page - focus) }
    for (key in victims) {
        if (totalBytes <= TILE_CACHE_BUDGET_BYTES) break
        val bitmap = cache.remove(key) ?: continue
        totalBytes -= if (bitmap.isRecycled) 0L else bitmap.allocationByteCount.toLong()
        runCatching { bitmap.recycle() }
    }
}

/**
 * Runs a blocking region render on IO while always delivering the resulting bitmap even if
 * the caller was cancelled mid-render. A cancelled allocation is recycled before returning.
 */
private suspend fun renderRegionSafely(
    renderer: PdfPageRenderer,
    pageIndex: Int,
    region: RectF,
    outWidth: Int,
    outHeight: Int,
): Bitmap? {
    val rendered = withContext(NonCancellable + Dispatchers.IO) {
        runCatching { renderer.renderRegion(pageIndex, region, outWidth, outHeight) }.getOrNull()
    }
    if (!currentCoroutineContext().isActive) {
        rendered?.let { runCatching { it.recycle() } }
        return null
    }
    return rendered
}
