package io.legado.app.model.localBook

import org.jsoup.nodes.Element
import org.jsoup.parser.ParseSettings
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * 纯 Kotlin 的最小 OOXML (.docx) 解析器，不依赖 Android，可直接跑 JVM 单元测试。
 *
 * 只读取正文所需部件：`word/document.xml`、`word/_rels/document.xml.rels`、
 * `word/styles.xml`、`word/numbering.xml`、`docProps/core.xml`；媒体资源按需从 zip 取字节，
 * 不把整本图片一次性加载进内存。输出语义 HTML，交给
 * [LocalBookSemanticHtml.plainText] 与
 * [io.legado.app.feature.reader.platform.ReaderLocalPresentationResolver.resolve]
 * 这条本地书共用通路。
 *
 * 标题章节策略与 [MarkdownFile] 对齐：样式 `outlineLvl` 0/1（Heading 1/2）是章节边界；
 * 3~6 级标题保留为章内 `<h3>`~`<h6>`；全文没有一二级标题时作为「全文」一章。
 */
object DocxParser {

    /** 单个 XML 部件上限，防止畸形/压缩炸弹文档撑爆内存。 */
    const val MAX_XML_BYTES = 32 * 1024 * 1024

    /** 与 [MarkdownImageSource.MAX_IMAGE_BYTES] 保持一致。 */
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

    private const val MAX_ENTRIES = 4096
    private const val EMU_PER_PIXEL = 9525 // 914400 EMU/inch ÷ 96 dpi

    /** 一级、二级标题拆章；与 MarkdownFile 的 `#`/`##` 策略一致。 */
    private const val MAX_CHAPTER_LEVEL = 2

    data class Chapter(
        val title: String,
        /** 1..6；0 表示无标题的「全文」或「前言」章。 */
        val headingLevel: Int,
        val html: String,
        val wordCount: Int,
    )

    data class Document(
        val chapters: List<Chapter>,
        val title: String?,
        val author: String?,
        /** zip 内有效媒体路径集合（如 `word/media/image1.png`）。 */
        val mediaEntries: Set<String>,
    )

    private data class StyleInfo(
        val basedOn: String? = null,
        val name: String? = null,
        val outlineLevel: Int? = null,
    )

    private data class InlineCtx(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val vertAlign: String? = null,
    )

    private data class ListFrame(val numId: String, val level: Int, val ordered: Boolean)

    /** 保存一次 parse 所需的样式/关系/编号上下文，避免可重入的全局可变状态。 */
    private class Builder(
        private val rels: Map<String, String>,
        private val styleOutlines: Map<String, Int>,
        private val listFormats: Map<String, Map<Int, Boolean>>,
    ) {
        val chapters = ArrayList<Chapter>()
        private val body = StringBuilder()
        private var charCount = 0
        private var title = "全文"
        private var headingLevel = 0
        private var started = false
        private val openLists = ArrayList<ListFrame>()
        private val pendingAnchors = ArrayList<String>()

        fun flush() {
            closeLists(0)
            if (started || body.toString().isNotBlank()) {
                chapters += Chapter(title, headingLevel, body.toString(), charCount)
            }
            body.setLength(0)
            charCount = 0
            title = "全文"
            headingLevel = 0
            started = false
            pendingAnchors.clear()
        }

        fun startChapter(chapterTitle: String, level: Int) {
            if (started || body.toString().isNotBlank()) {
                // 第一个标题前的独立正文作为「前言」，与 MarkdownFile 一致。
                if (!started) {
                    title = "前言"
                    headingLevel = 0
                }
                flush()
            }
            title = chapterTitle
            headingLevel = level
            started = true
        }

        fun queueAnchors(names: List<String>) {
            pendingAnchors.addAll(names.map(::safeAnchor))
        }

        fun append(html: String, textChars: Int) {
            if (pendingAnchors.isNotEmpty()) {
                for (anchor in pendingAnchors) {
                    body.append("<span id=\"").append(escapeHtml(anchor)).append("\"></span>")
                }
                pendingAnchors.clear()
            }
            body.append(html)
            charCount += textChars
        }

        /** 处理段落的 `<w:numPr>`；返回该段落是否作为列表项输出。 */
        fun beginList(numId: String?, level: Int): Boolean {
            if (numId == null) {
                closeLists(0)
                return false
            }
            val ordered = listFormats[numId]?.get(level) ?: false
            val frame = ListFrame(numId, level, ordered)
            val common = openLists.zip((0..level).map { frame.copy(level = it) })
                .takeWhile { (a, b) -> a == b }.size
            closeLists(common)
            while (openLists.size <= level) {
                val pad = frame.copy(level = openLists.size)
                body.append(if (pad.ordered) "<ol>" else "<ul>")
                openLists += pad
            }
            return true
        }

        fun closeLists(depth: Int) {
            while (openLists.size > depth) {
                val frame = openLists.removeAt(openLists.lastIndex)
                body.append(if (frame.ordered) "</ol>" else "</ul>")
            }
        }

        fun outlineOf(styleId: String?): Int? = styleId?.let { styleOutlines[it] }

        fun resolveHref(relId: String?): String? = relId?.let { rels[it] }

        fun renderInline(parent: Element, ctx: InlineCtx): String {
            val out = StringBuilder()
            for (child in parent.children()) {
                when (child.tagName()) {
                    "w:t" -> out.append(escapeHtml(child.wholeText()))
                    "w:tab" -> out.append(' ')
                    "w:br", "w:cr" -> if (child.attrOrNull("w:type") != "page") out.append("<br/>")
                    "w:del", "w:moveFrom" -> Unit // 修订删除内容不进入正文
                    "w:r", "w:smartTag", "w:sdtContent" -> {
                        val runCtx = applyRunProps(child, ctx)
                        val inner = renderInline(child, runCtx)
                        out.append(wrapInline(inner, runCtx))
                    }
                    "w:ins" -> out.append(renderInline(child, ctx))
                    "w:hyperlink" -> {
                        val href = resolveHref(child.attrOrNull("r:id"))
                            ?: child.attrOrNull("w:anchor")?.takeIf(String::isNotBlank)
                                ?.let { "#${safeAnchor(it)}" }
                        val safeHref = href?.takeIf {
                            it.startsWith("#") || it.startsWith("http://", true) ||
                                it.startsWith("https://", true) || it.startsWith("mailto:", true)
                        }
                        val inner = renderInline(child, ctx)
                        if (safeHref != null && inner.isNotBlank()) {
                            out.append("<a href=\"").append(escapeHtml(safeHref)).append("\">")
                                .append(inner).append("</a>")
                        } else out.append(inner)
                    }
                    "w:drawing", "w:pict", "w:object" -> renderImage(child)?.let(out::append)
                    "w:bookmarkStart", "w:bookmarkEnd", "w:pPr", "w:rPr", "w:sectPr", "w:proofErr" -> Unit
                    else -> {
                        // 内容控件、域等未知容器：继续向下收集可见文本，不把标签漏进 HTML。
                        if (child.children().isNotEmpty()) out.append(renderInline(child, ctx))
                        else if (child.text().isNotBlank()) out.append(escapeHtml(child.text()))
                    }
                }
            }
            return out.toString()
        }

        private fun applyRunProps(run: Element, ctx: InlineCtx): InlineCtx {
            val rPr = run.child("w:rPr") ?: return ctx
            fun flag(tag: String): Boolean? {
                val el = rPr.child(tag) ?: return null
                val value = el.attrOrNull("w:val") ?: return true
                return !value.equals("0") && !value.equals("false", true) && !value.equals("none", true)
            }
            return ctx.copy(
                bold = flag("w:b") ?: flag("w:bCs") ?: ctx.bold,
                italic = flag("w:i") ?: flag("w:iCs") ?: ctx.italic,
                underline = flag("w:u") ?: ctx.underline,
                strike = (flag("w:strike") ?: false) || (flag("w:dstrike") ?: false) || ctx.strike,
                vertAlign = rPr.child("w:vertAlign")?.attrOrNull("w:val")?.lowercase() ?: ctx.vertAlign,
            )
        }

        private fun wrapInline(inner: String, ctx: InlineCtx): String {
            if (inner.isEmpty()) return inner
            var result = inner
            if (ctx.bold) result = "<strong>$result</strong>"
            if (ctx.italic) result = "<em>$result</em>"
            if (ctx.underline) result = "<u>$result</u>"
            if (ctx.strike) result = "<s>$result</s>"
            when (ctx.vertAlign) {
                "superscript" -> result = "<sup>$result</sup>"
                "subscript" -> result = "<sub>$result</sub>"
            }
            return result
        }

        private fun renderImage(element: Element): String? {
            val blip = findDescendant(element, "a:blip")
            val relId = blip?.attrOrNull("r:embed") ?: blip?.attrOrNull("r:link")
                ?: findDescendant(element, "v:imagedata")?.attrOrNull("r:id")
                ?: findDescendant(element, "v:imagedata")?.attrOrNull("o:relid")
            val src = resolveHref(relId) ?: return null
            if (!src.startsWith("word/media/", ignoreCase = true)) return null
            val attrs = StringBuilder(" src=\"").append(escapeHtml(src)).append('"')
            val docPr = findDescendant(element, "wp:docPr")
            val alt = docPr?.attrOrNull("descr")?.takeIf(String::isNotBlank) ?: docPr?.attrOrNull("title")
            if (!alt.isNullOrBlank()) attrs.append(" alt=\"").append(escapeHtml(alt)).append('"')
            val extent = findDescendant(element, "wp:extent")
            val cx = extent?.attrOrNull("cx")?.toLongOrNull()
            val cy = extent?.attrOrNull("cy")?.toLongOrNull()
            if (cx != null && cx > 0 && cy != null && cy > 0) {
                attrs.append(" width=\"").append(maxOf(1, cx / EMU_PER_PIXEL)).append('"')
                    .append(" height=\"").append(maxOf(1, cy / EMU_PER_PIXEL)).append('"')
            }
            return "<img$attrs/>"
        }

        fun renderBlockParagraph(p: Element) {
            val pPr = p.child("w:pPr")
            val outlineFromPr = pPr?.child("w:outlineLvl")?.attrOrNull("w:val")?.toIntOrNull()?.plus(1)
            val styleId = pPr?.child("w:pStyle")?.attrOrNull("w:val")
            val heading = outlineFromPr ?: outlineOf(styleId)

            val plainTitle = StringBuilder()
            val textChars = collectPlainText(p, plainTitle)
            val titleText = plainTitle.toString().trim()

            if (heading != null && heading in 1..MAX_CHAPTER_LEVEL && titleText.isNotEmpty()) {
                startChapter(titleText, heading)
                // 标题行不作为正文，但标题上的书签需要保留为章内锚点，供内部链接跳转。
                queueAnchors(p.children("w:bookmarkStart").mapNotNull { it.attrOrNull("w:name") })
                return
            }

            val numPr = pPr?.child("w:numPr")
            val numId = numPr?.child("w:numId")?.attrOrNull("w:val")
            val ilvl = numPr?.child("w:ilvl")?.attrOrNull("w:val")?.toIntOrNull() ?: 0
            val isListItem = beginList(if (numId == "0") null else numId, ilvl)

            val attrs = StringBuilder()
            val anchor = p.children("w:bookmarkStart").firstNotNullOfOrNull { it.attrOrNull("w:name") }
                ?.takeIf(String::isNotBlank)?.let(::safeAnchor)
            if (anchor != null) attrs.append(" id=\"").append(escapeHtml(anchor)).append('"')
            val align = when (pPr?.child("w:jc")?.attrOrNull("w:val")?.lowercase()) {
                "center" -> "center"
                "right", "end" -> "right"
                "left", "start" -> "left"
                "both", "distribute" -> "justify"
                else -> null
            }
            if (align != null && heading == null) {
                attrs.append(" style=\"text-align: ").append(align).append('"')
            }

            val inner = renderInline(p, InlineCtx())
            if (inner.isBlank() && anchor == null) return
            val tag = when {
                heading in 3..6 -> "h$heading"
                isListItem -> "li"
                else -> "p"
            }
            append("<$tag$attrs>$inner</$tag>", textChars)
        }

        fun renderTable(table: Element) {
            closeLists(0)
            val sb = StringBuilder("<table>")
            var chars = 0
            for (row in table.children("w:tr")) {
                sb.append("<tr>")
                for (cell in row.children("w:tc")) {
                    sb.append("<td>")
                    var first = true
                    for (p in cell.children("w:p")) {
                        if (!first) sb.append("<br/>")
                        first = false
                        sb.append(renderInline(p, InlineCtx()))
                    }
                    sb.append("</td>")
                }
                sb.append("</tr>")
            }
            sb.append("</table>")
            append(sb.toString(), chars)
        }
    }

    /**
     * 解析 .docx 输入流。非 docx（例如旧版 OLE2 `.doc`）会抛出带明确原因的 IllegalArgumentException。
     */
    fun parse(input: InputStream): Document {
        val parts = readParts(input)
        val documentXml = parts["word/document.xml"]
            ?: throw IllegalArgumentException("不是有效的 .docx 文件：缺少 word/document.xml")
        val rels = parseRelationships(parts["word/_rels/document.xml.rels"])
        val styles = parseStyles(parts["word/styles.xml"])
        val listFormats = parseNumbering(parts["word/numbering.xml"])
        val core = parts["docProps/core.xml"]?.let(::parseXml)

        val bodyEl = parseXml(documentXml).child("w:body")
            ?: throw IllegalArgumentException("不是有效的 .docx 文件：缺少 w:body")
        val builder = Builder(rels, styles, listFormats)
        for (child in bodyEl.children()) {
            when (child.tagName()) {
                "w:p" -> builder.renderBlockParagraph(child)
                "w:tbl" -> builder.renderTable(child)
                "w:sdt" -> child.child("w:sdtContent")?.children()?.forEach { inner ->
                    when (inner.tagName()) {
                        "w:p" -> builder.renderBlockParagraph(inner)
                        "w:tbl" -> builder.renderTable(inner)
                    }
                }
            }
        }
        builder.flush()
        if (builder.chapters.isEmpty()) {
            builder.chapters += Chapter("全文", 0, "", 0)
        }
        return Document(
            chapters = builder.chapters,
            title = core?.child("dc:title")?.text()?.trim()?.takeIf(String::isNotEmpty),
            author = core?.child("dc:creator")?.text()?.trim()?.takeIf(String::isNotEmpty),
            mediaEntries = parts.keys.filter { it.startsWith("word/media/", ignoreCase = true) }.toSet(),
        )
    }

    /** 按 normalized zip 路径读取内嵌图片。拒绝路径穿越与超大文件。 */
    fun readImage(input: InputStream, src: String): ByteArray? {
        val entry = normalizeZipPath("", src) ?: return null
        if (!entry.startsWith("word/media/", ignoreCase = true)) return null
        val zip = ZipInputStream(input)
        while (true) {
            val current = zip.nextEntry ?: break
            if (current.name.equals(entry, ignoreCase = true)) {
                val bytes = zip.readBounded(MAX_IMAGE_BYTES + 1)
                return if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) null else bytes
            }
        }
        return null
    }

    private fun readParts(input: InputStream): Map<String, String> {
        val zip = ZipInputStream(input)
        val parts = HashMap<String, String>()
        var count = 0
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.isDirectory) continue
            count++
            if (count > MAX_ENTRIES) break
            val name = entry.name
            if (name in NEEDED_PARTS) {
                val bytes = zip.readBounded(MAX_XML_BYTES + 1)
                if (bytes.size <= MAX_XML_BYTES) {
                    parts[name] = String(bytes, Charsets.UTF_8)
                }
            } else if (name.startsWith("word/media/", ignoreCase = true)) {
                // 只登记路径，二进制内容留待 readImage 按需读取。
                parts[name] = ""
            }
        }
        return parts
    }

    private val NEEDED_PARTS = setOf(
        "word/document.xml",
        "word/_rels/document.xml.rels",
        "word/styles.xml",
        "word/numbering.xml",
        "docProps/core.xml",
    )

    // OOXML 标签大小写有语义（w:p / r:id / a:blip），必须保留原始大小写。
    // 返回文档根元素（如 w:document / w:styles），而非 jsoup 的 #root 包装节点。
    private fun parseXml(xml: String): Element =
        Parser.xmlParser().settings(ParseSettings.preserveCase).parseInput(xml, "")
            .children().firstOrNull() ?: Element("empty")

    private fun parseRelationships(xml: String?): Map<String, String> {
        if (xml == null) return emptyMap()
        val out = HashMap<String, String>()
        for (rel in parseXml(xml).children("Relationship")) {
            val id = rel.attrOrNull("Id") ?: continue
            val target = rel.attrOrNull("Target") ?: continue
            val external = rel.attrOrNull("TargetMode").equals("External", ignoreCase = true)
            val resolved = if (external) {
                if (target.startsWith("http://", true) || target.startsWith("https://", true) ||
                    target.startsWith("mailto:", true)
                ) target else continue
            } else {
                normalizeZipPath("word", target) ?: continue
            }
            out[id] = resolved
        }
        return out
    }

    private fun parseStyles(xml: String?): Map<String, Int> {
        if (xml == null) return emptyMap()
        val raw = HashMap<String, StyleInfo>()
        for (style in parseXml(xml).children("w:style")) {
            val id = style.attrOrNull("w:styleId") ?: continue
            val basedOn = style.child("w:basedOn")?.attrOrNull("w:val")
            val name = style.child("w:name")?.attrOrNull("w:val")
            val outline = style.child("w:pPr")?.child("w:outlineLvl")?.attrOrNull("w:val")?.toIntOrNull()
            raw[id] = StyleInfo(basedOn, name, outline)
        }
        val resolved = HashMap<String, Int>()
        fun resolve(id: String, depth: Int): Int? {
            if (depth > 8) return null
            resolved[id]?.let { return it }
            val info = raw[id] ?: return null
            val level = info.outlineLevel?.plus(1)
                ?: headingLevelFromName(id) ?: info.name?.let(::headingLevelFromName)
                ?: info.basedOn?.let { resolve(it, depth + 1) }
            if (level != null) resolved[id] = level
            return level
        }
        raw.keys.forEach { resolve(it, 0) }
        return resolved
    }

    private fun headingLevelFromName(name: String): Int? {
        val match = Regex("(?i)^\\s*(?:heading|标题)\\s*([1-9])\\s*$").matchEntire(name)
            ?: Regex("(?i)^\\s*heading([1-9])\\s*$").matchEntire(name)
            ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    /** numId -> (ilvl -> 是否有序)。仅解析 numFmt，够语义列表使用。 */
    private fun parseNumbering(xml: String?): Map<String, Map<Int, Boolean>> {
        if (xml == null) return emptyMap()
        val abstract = HashMap<String, Map<Int, Boolean>>()
        val numbering = parseXml(xml)
        for (num in numbering.children("w:abstractNum")) {
            val id = num.attrOrNull("w:abstractNumId") ?: continue
            val levels = HashMap<Int, Boolean>()
            for (lvl in num.children("w:lvl")) {
                val ilvl = lvl.attrOrNull("w:ilvl")?.toIntOrNull() ?: continue
                val fmt = lvl.child("w:numFmt")?.attrOrNull("w:val").orEmpty()
                levels[ilvl] = fmt in ORDERED_NUM_FORMATS
            }
            abstract[id] = levels
        }
        val out = HashMap<String, Map<Int, Boolean>>()
        for (num in numbering.children("w:num")) {
            val id = num.attrOrNull("w:numId") ?: continue
            val absId = num.child("w:abstractNumId")?.attrOrNull("w:val") ?: continue
            abstract[absId]?.let { out[id] = it }
        }
        return out
    }

    private fun collectPlainText(element: Element, out: StringBuilder): Int {
        var count = 0
        for (child in element.children()) {
            when (child.tagName()) {
                "w:t" -> {
                    val text = child.wholeText()
                    out.append(text)
                    count += text.count { !it.isWhitespace() }
                }
                "w:del", "w:moveFrom" -> Unit
                else -> count += collectPlainText(child, out)
            }
        }
        return count
    }

    private fun findDescendant(root: Element, tag: String): Element? {
        for (child in root.children()) {
            if (child.tagName() == tag) return child
            findDescendant(child, tag)?.let { return it }
        }
        return null
    }

    private fun Element.child(tag: String): Element? = children().firstOrNull { it.tagName() == tag }

    private fun Element.children(tag: String): List<Element> = children().filter { it.tagName() == tag }

    private fun Element.attrOrNull(name: String): String? =
        attributes().get(name).takeIf { !it.isNullOrBlank() }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (total < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - total))
            if (n <= 0) break
            out.write(buffer, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    /** 解析 OPC part 相对路径；不允许 `..` 逃出 zip 根目录。 */
    private fun normalizeZipPath(baseDir: String, target: String): String? {
        val cleaned = target.replace('\\', '/').substringBefore('#').substringBefore('?')
        if (cleaned.isEmpty()) return null
        val segments = ArrayList<String>()
        if (baseDir.isNotEmpty()) segments.addAll(baseDir.split('/').filter { it.isNotEmpty() })
        for (part in cleaned.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.lastIndex)
                else -> segments.add(part)
            }
        }
        return segments.joinToString("/").takeIf(String::isNotEmpty)
    }

    private fun safeAnchor(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it in "-_.:" }.ifEmpty { "anchor" }

    private fun escapeHtml(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    private val ORDERED_NUM_FORMATS = setOf(
        "decimal", "decimalZero", "upperRoman", "lowerRoman", "upperLetter", "lowerLetter",
        "ordinal", "cardinalText", "ordinalText", "chicago", "ideographDigital",
        "japaneseCounting", "chineseCounting", "chineseCountingThousand",
    )
}
