package io.legado.app.feature.reader.core.model

import java.text.DecimalFormat

enum class ReaderTipValueType {
    NONE,
    CHAPTER_TITLE,
    TIME,
    BATTERY,
    PAGE,
    TOTAL_PROGRESS,
    PAGE_AND_TOTAL,
    BOOK_NAME,
    TIME_BATTERY,
    CHAPTER_INDEX_AND_TOTAL,
    CHAPTER_TITLE_ARROW,
    CUSTOM,
    WHOLE_BOOK_PAGE,
    WHOLE_BOOK_PAGE_AND_PROGRESS,
}

data class ReaderTipValueContext(
    val bookName: String,
    val chapterTitle: String,
    val time: String,
    val batteryPercent: Int,
    val chapterIndex: Int,
    val chapterCount: Int,
    val pageIndex: Int,
    val pageCount: Int,
    val readProgress: String,
    /** 页数文案：章还没排出任何页时是 `-`（对照旧 `PageView.setProgress` 的 `pageSizeInt <= 0` 分支）。 */
    val pageCountText: String = pageCount.toString(),
    /** 整书页数文案，已按旧 `whole_book_page_*` 字符串本地化并带 `- / -` 兜底。 */
    val wholeBookPageText: String = "",
    val wholeBookPageIndex: Int? = null,
    val wholeBookPageCount: Int? = null,
)

object ReaderTipValueFormatter {
    fun format(
        type: ReaderTipValueType,
        context: ReaderTipValueContext,
        customTemplate: String = "",
    ): String = with(context) {
        when (type) {
            ReaderTipValueType.NONE -> ""
            ReaderTipValueType.CHAPTER_TITLE -> chapterTitle
            ReaderTipValueType.TIME -> time
            ReaderTipValueType.BATTERY -> "$batteryPercent%"
            ReaderTipValueType.PAGE -> pageText()
            ReaderTipValueType.TOTAL_PROGRESS -> readProgress
            ReaderTipValueType.PAGE_AND_TOTAL -> "${pageText()}  $readProgress"
            ReaderTipValueType.BOOK_NAME -> bookName
            ReaderTipValueType.TIME_BATTERY -> "$time $batteryPercent%"
            ReaderTipValueType.CHAPTER_INDEX_AND_TOTAL -> "${chapterIndex + 1}/$chapterCount"
            ReaderTipValueType.CHAPTER_TITLE_ARROW -> chapterTitle
            ReaderTipValueType.CUSTOM -> resolveCustom(customTemplate, context)
            ReaderTipValueType.WHOLE_BOOK_PAGE -> wholeBookPage()
            ReaderTipValueType.WHOLE_BOOK_PAGE_AND_PROGRESS -> "${wholeBookPage()}  $readProgress"
        }
    }

    /**
     * 普通页码优先显示整书页码。取不到整书页数（例如在线书尚未估算）时才退回章内页码。
     * “全文页数”类提示仍走各自带本地化前缀的 [wholeBookPageText] 格式。
     */
    private fun ReaderTipValueContext.pageText(): String {
        val wholeIndex = wholeBookPageIndex
        val wholeCount = wholeBookPageCount
        return if (wholeIndex != null && wholeCount != null && wholeCount > 0) {
            "$wholeIndex/$wholeCount"
        } else {
            "${pageIndex + 1}/$pageCountText"
        }
    }

    /**
     * 整书页数文案。生产路径由宿主用 `whole_book_page_*` 字符串本地化后传入（含 `全文 - / -`
     * 兜底）；未提供时退回旧行为，只给页码，绝不让该槽位变成空字符串。
     */
    private fun ReaderTipValueContext.wholeBookPage(): String =
        wholeBookPageText.ifBlank {
            "${wholeBookPageIndex ?: pageIndex + 1}/${wholeBookPageCount ?: pageCount}"
        }

    private fun resolveCustom(template: String, context: ReaderTipValueContext): String {
        val wholeIndex = context.wholeBookPageIndex ?: context.pageIndex + 1
        val wholeCount = context.wholeBookPageCount ?: context.pageCount
        return template
            .replace("{BookName}", context.bookName)
            .replace("{ChapterTitle}", context.chapterTitle)
            .replace("{Time}", context.time)
            .replace("{BatteryPercent}", "${context.batteryPercent}%")
            .replace("{ChapterIndex}", (context.chapterIndex + 1).toString())
            .replace("{ChapterSize}", context.chapterCount.toString())
            .replace("{PageIndex}", (context.pageIndex + 1).toString())
            .replace("{PageSize}", context.pageCountText)
            .replace("{PageRemaining}", context.pageRemainingText())
            .replace("{ReadProgress}", context.readProgress)
            .replace("{FullPageIndex}", wholeIndex.toString())
            .replace("{FullPageSize}", wholeCount.toString())
    }

    /**
     * 对照旧 `formatCustomTipPageRemaining`：只有"章还没排出页、余量无从算起"时给 `-`，
     * 其余（含排版中但已有页）都给数字。
     */
    private fun ReaderTipValueContext.pageRemainingText(): String =
        if (pageCountText == UNKNOWN_PAGE_COUNT) UNKNOWN_PAGE_COUNT
        else (pageCount - pageIndex - 1).coerceAtLeast(0).toString()

    const val UNKNOWN_PAGE_COUNT = "-"
}

/**
 * 阅读进度：有整书页数时按整书页码计算，避免把大量前置小章节按“章节数量”摊成 78% 之类的虚高进度。
 * 没有整书页数时退回旧的“章节序号 + 章内页”算法；未真正到最后一页不显示 100%。
 */
internal fun readerProgressText(
    chapterIndex: Int,
    chapterCount: Int,
    pageIndex: Int,
    pageCount: Int,
    wholeBookPageIndex: Int? = null,
    wholeBookPageCount: Int? = null,
): String {
    if (chapterCount <= 0) return "0.0%"
    val formatter = DecimalFormat("0.0%")
    if (wholeBookPageIndex != null && wholeBookPageCount != null && wholeBookPageCount > 0) {
        val current = wholeBookPageIndex.coerceIn(1, wholeBookPageCount)
        var progress = formatter.format(current.toDouble() / wholeBookPageCount)
        if (progress == "100.0%" &&
            (chapterIndex + 1 != chapterCount || pageIndex + 1 != pageCount)
        ) {
            progress = "99.9%"
        }
        return progress
    }
    if (pageCount <= 0) {
        if (chapterIndex == 0) return "0.0%"
        return formatter.format((chapterIndex + 1.0) / chapterCount)
    }
    var progress = formatter.format(
        chapterIndex.toDouble() / chapterCount +
            (pageIndex + 1.0) / (chapterCount * pageCount.toDouble()),
    )
    if (progress == "100.0%" &&
        (chapterIndex + 1 != chapterCount || pageIndex + 1 != pageCount)
    ) {
        progress = "99.9%"
    }
    return progress
}
