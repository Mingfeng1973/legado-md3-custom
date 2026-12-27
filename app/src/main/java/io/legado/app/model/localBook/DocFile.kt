package io.legado.app.model.localBook

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.feature.reader.core.source.ReaderLocalPresentation
import io.legado.app.feature.reader.platform.ReaderLocalPresentationResolver
import io.legado.app.help.book.isLocalModified
import io.legado.app.help.book.upKind
import io.legado.app.model.localBook.doc.DocBinaryParser
import io.legado.app.model.localBook.doc.DocChapter
import io.legado.app.model.localBook.doc.DocHtml
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.StringUtils
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * 本地 Word 97-2003 (.doc) 适配层。
 *
 * 与 [MarkdownFile] 同构：解析一次得到章节列表，每章由 [DocHtml] 生成语义 HTML，
 * 纯文本通道走 [LocalBookSemanticHtml.plainText]，富文本通道走
 * [ReaderLocalPresentationResolver.resolve]，复用现有的本地书 + HTML/Markdown 阅读链路。
 * 章节边界：Word 大纲级别 1-2（或未使用标题样式时的保守中英文「第 X 章」启发式）；
 * 标题段落作为目录标题并从正文剥离，3 级及以下标题保留在正文中输出为 h3-h6。
 */
class DocFile private constructor(private var book: Book) {

    companion object : BaseLocalBookParse {
        private var docFile: DocFile? = null

        @Synchronized
        private fun getDocFile(book: Book): DocFile {
            val current = docFile
            if (current == null || current.book.bookUrl != book.bookUrl || book.isLocalModified()) {
                docFile = DocFile(book)
                return docFile!!
            }
            current.book = book
            return current
        }

        @Synchronized
        override fun upBookInfo(book: Book) {
            getDocFile(book).upBookInfo()
        }

        @Synchronized
        override fun getChapterList(book: Book): ArrayList<BookChapter> {
            return getDocFile(book).getChapterList()
        }

        @Synchronized
        override fun getContent(book: Book, chapter: BookChapter): String? {
            return getDocFile(book).getContent(chapter)
        }

        @Synchronized
        fun getPresentation(book: Book, chapter: BookChapter): ReaderLocalPresentation? {
            return getDocFile(book).getPresentation(chapter)
        }

        @Synchronized
        override fun getImage(book: Book, href: String): InputStream? = null

        @Synchronized
        fun clear() {
            docFile = null
        }
    }

    private class ParsedChapter(
        val title: String,
        val html: String,
        val plain: String,
    )

    private var parsedChapters: List<ParsedChapter>? = null

    private fun loadChapters(): List<ParsedChapter> {
        parsedChapters?.let { return it }
        val bytes = LocalBook.getBookInputStream(book).use { input ->
            readLimited(input)
        }
        val document = try {
            DocBinaryParser.parse(bytes)
        } catch (e: Exception) {
            throw IOException(e.message ?: "解析 Word .doc 失败", e)
        }
        val chapters: List<DocChapter> = DocHtml.splitChapters(document.paragraphs)
        val result = chapters.map { chapter ->
            val html = DocHtml.html(chapter.paragraphs)
            ParsedChapter(
                title = chapter.title,
                html = html,
                plain = LocalBookSemanticHtml.plainText(html),
            )
        }
        parsedChapters = result
        return result
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > DocBinaryParser.MAX_FILE_BYTES) {
                throw IOException("Word .doc 文件过大，超过 ${DocBinaryParser.MAX_FILE_BYTES / (1024 * 1024)}MB 限制")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun getChapterList(): ArrayList<BookChapter> {
        val chapters = loadChapters()
        val list = ArrayList<BookChapter>(chapters.size)
        var totalChars = 0
        chapters.forEachIndexed { index, chapter ->
            val charCount = chapter.plain.length
            totalChars += charCount
            list.add(
                BookChapter().apply {
                    title = chapter.title
                    bookUrl = book.bookUrl
                    this.index = index
                    url = MD5Utils.md5Encode16(book.originName + index + title)
                    wordCount = StringUtils.wordCountFormat(charCount)
                }
            )
        }
        book.wordCount = StringUtils.wordCountFormat(totalChars)
        book.upKind()
        return list
    }

    private fun chapterAt(chapter: BookChapter): ParsedChapter? {
        val chapters = loadChapters()
        return chapters.getOrNull(chapter.index)
            ?: chapters.firstOrNull { it.title == chapter.title }
    }

    private fun getContent(chapter: BookChapter): String? {
        return chapterAt(chapter)?.plain
    }

    private fun getPresentation(chapter: BookChapter): ReaderLocalPresentation? {
        val html = chapterAt(chapter)?.html ?: return null
        if (html.isBlank()) return null
        return ReaderLocalPresentationResolver.resolve(html)
    }

    private fun upBookInfo() {
        if (book.name.isBlank()) {
            book.name = book.originName.substringBeforeLast('.', book.originName)
        }
    }
}