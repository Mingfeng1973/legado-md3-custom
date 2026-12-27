package io.legado.app.model.localBook.doc

/** 一个可进入目录的 .doc 章节（标题段落已从正文中剥离）。 */
data class DocChapter(
    val title: String,
    val paragraphs: List<DocParagraph>,
    val startsWithHeading: Boolean,
)

/**
 * 把 [DocParagraph] 映射到阅读器支持的语义 HTML（h1-h6 / p，可选 text-align）。
 * 纯 Kotlin，无 Android/Jsoup 依赖，便于 JVM 单测；正文一律转义，绝不直通原始 HTML。
 */
object DocHtml {

    private const val TOP_HEADING_MAX = 2

    fun splitChapters(paragraphs: List<DocParagraph>): List<DocChapter> {
        if (paragraphs.isEmpty()) return emptyList()
        val hasTopHeading = paragraphs.any {
            val level = it.headingLevel
            level != null && level <= TOP_HEADING_MAX
        }
        if (!hasTopHeading) {
            return listOf(DocChapter("全文", paragraphs, false))
        }
        val chapters = ArrayList<DocChapter>()
        var index = 0
        val preface = ArrayList<DocParagraph>()
        while (index < paragraphs.size && !isTopHeading(paragraphs[index])) {
            preface.add(paragraphs[index])
            index++
        }
        if (preface.isNotEmpty()) {
            chapters.add(DocChapter("前言", preface, false))
        }
        while (index < paragraphs.size) {
            val heading = paragraphs[index]
            val title = heading.text.trim().ifBlank { "无标题章节" }
            val body = ArrayList<DocParagraph>()
            index++
            while (index < paragraphs.size && !isTopHeading(paragraphs[index])) {
                body.add(paragraphs[index])
                index++
            }
            chapters.add(DocChapter(title, body, true))
        }
        return chapters
    }

    private fun isTopHeading(paragraph: DocParagraph): Boolean {
        val level = paragraph.headingLevel ?: return false
        return level <= TOP_HEADING_MAX
    }

    fun html(paragraphs: List<DocParagraph>): String {
        if (paragraphs.isEmpty()) return ""
        return paragraphs.joinToString("\n") { paragraph ->
            val level = paragraph.headingLevel
            val tag = if (level != null) "h${level.coerceIn(1, 6)}" else "p"
            val style = paragraph.alignment?.let { " style=\"text-align:$it\"" } ?: ""
            "<$tag$style>${escapeText(paragraph.text)}</$tag>"
        }
    }

    private fun escapeText(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\n' -> sb.append("<br/>")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}