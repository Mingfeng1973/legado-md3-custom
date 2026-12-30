package io.legado.app.feature.reader

import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import io.legado.app.feature.reader.core.model.ReaderElement

/**
 * 竖排（古书）正文逐字绘制。
 *
 * 分页层已经把每个字的格子转置成「列宽 × 字高」的竖向单元格（见 ReaderVerticalLayout）。
 * 这里不对整页做旋转，而是：
 * - CJK 全角字符：在格内正立居中逐字绘制；
 * - 全角标点：优先映射到 Unicode 竖排专用字形（如 `，`→`︐`、`。`→`︒`、`「`→`﹁`），
 *   字体缺字时回退原字符正立绘制；
 * - ASCII 半角字符（数字、拉丁字母等）：整字顺时针旋转 90° 绘制，符合竖排混排习惯；
 * - 空白与零宽字符不绘制。
 */
private val VERTICAL_FORMS: Map<Char, Char> = mapOf(
    '，' to '\uFE10', // ︐
    '、' to '\uFE11', // ︑
    '。' to '\uFE12', // ︒
    '：' to '\uFE13', // ︓
    '；' to '\uFE14', // ︔
    '！' to '\uFE15', // ︕
    '？' to '\uFE16', // ︖
    '〖' to '\uFE17', // ︗
    '〗' to '\uFE18', // ︘
    '…' to '\uFE19', // ︙
    '‥' to '\uFE30', // ︰
    '—' to '\uFE31', // ︱
    '–' to '\uFE32', // ︲
    '‘' to '\uFE41', // ﹁
    '’' to '\uFE42', // ﹂
    '“' to '\uFE41', // ﹁
    '”' to '\uFE42', // ﹂
    '「' to '\uFE41', // ﹁
    '」' to '\uFE42', // ﹂
    '『' to '\uFE43', // ﹃
    '』' to '\uFE44', // ﹄
    '（' to '\uFE35', // ︵
    '）' to '\uFE36', // ︶
    '〔' to '\uFE39', // ︹
    '〕' to '\uFE3A', // ︺
    '【' to '\uFE3B', // ︻
    '】' to '\uFE3C', // ︼
    '《' to '\uFE3D', // ︽
    '》' to '\uFE3E', // ︾
    '〈' to '\uFE3F', // ︿
    '〉' to '\uFE40', // ﹀
)

internal fun verticalFormOf(ch: Char): Char = VERTICAL_FORMS[ch] ?: ch

/** 该字符在竖排时会改用 Unicode 竖排专用字形（如 引号 → ﹁﹂）。 */
internal fun hasVerticalForm(ch: Char): Boolean = VERTICAL_FORMS.containsKey(ch)

internal fun drawVerticalTextElement(canvas: Canvas, element: ReaderElement.Text, paint: Paint) {
    val raw = element.value
    if (raw.isEmpty()) return
    if (raw.all { it == ' ' || it == '\u3000' || it == '\t' || it == '\n' || it == '\u200B' }) {
        return
    }
    val bounds = element.bounds
    val centerX = (bounds.left + bounds.right) / 2f
    val centerY = (bounds.top + bounds.bottom) / 2f
    paint.textAlign = Paint.Align.LEFT
    paint.isUnderlineText = false
    val metrics = paint.fontMetrics
    val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
    if (raw.all { it.code < 0x80 }) {
        // 半角西文/数字：顺时针转 90° 沿列方向排布（字头朝右）。
        val textWidth = paint.measureText(raw)
        val save = canvas.save()
        canvas.rotate(90f, centerX, centerY)
        canvas.drawText(raw, centerX - textWidth / 2f, baseline, paint)
        canvas.restoreToCount(save)
        return
    }
    val mapped = buildString(raw.length) {
        for (ch in raw) append(verticalFormOf(ch))
    }
    val text = if (mapped == raw || hasVerticalFormGlyphs(paint, mapped)) mapped else raw
    val textWidth = paint.measureText(text)
    canvas.drawText(text, centerX - textWidth / 2f, baseline, paint)
}

private fun hasVerticalFormGlyphs(paint: Paint, text: String): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) paint.hasGlyph(text) else true