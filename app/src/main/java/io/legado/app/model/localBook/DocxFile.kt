package io.legado.app.model.localBook

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.exception.EmptyFileException
import io.legado.app.feature.reader.core.source.ReaderLocalPresentation
import io.legado.app.feature.reader.platform.ReaderLocalPresentationResolver
import io.legado.app.help.book.isLocalModified
import io.legado.app.help.book.upKind
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.StringUtils
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * 本地 Word 文档（.docx）接入层。
 *
 * 与 [MarkdownFile] 同构：[DocxParser] 把 OOXML 转成章节语义 HTML，
 * 纯文本交给 [LocalBookSemanticHtml.plainText]，
 * 富文本交给 [ReaderLocalPresentationResolver.resolve]，与 EPUB/Markdown 共用阅读通路。
 * 图片 src 为 zip 内路径（如 `word/media/image1.png`），由 [ImageProvider] 调 [getImage] 取字节。
 */
class DocxFile(private var book: Book) {

    companion object {
        private var docxFile: DocxFile? = null

        @Synchronized
        private fun getDocxFile(book: Book): DocxFile {
            if (docxFile == null || docxFile?.book?.bookUrl != book.bookUrl || book.isLocalModified()) {
                docxFile = DocxFile(book)
                return docxFile!!
            }
            docxFile?.book = book
            return docxFile!!
        }

        @Synchronized
        @Throws(FileNotFoundException::class, EmptyFileException::class)
        fun getChapterList(book: Book): ArrayList<BookChapter> = getDocxFile(book).getChapterList()

        @Synchronized
        fun getContent(book: Book, chapter: BookChapter): String = getDocxFile(book).getContent(chapter)

        @Synchronized
        fun getPresentation(book: Book, chapter: BookChapter): ReaderLocalPresentation? =
            getDocxFile(book).getPresentation(chapter)

        /** 按 zip 内媒体路径读取内嵌图片；与 [MarkdownFile.getImage] 一样返回可关闭的流。 */
        @Synchronized
        fun getImage(book: Book, src: String): InputStream? {
            val bytes = DocxParser.readImage(LocalBook.getBookInputStream(book), src) ?: return null
            return ByteArrayInputStream(bytes)
        }

        @Synchronized
        fun upBookInfo(book: Book) {
            getDocxFile(book).upBookInfo()
        }

        @Synchronized
        fun clear() {
            docxFile = null
        }
    }

    private var parsed: DocxParser.Document? = null
    private var cachedChapterIndex = -1
    private var cachedHtml: String? = null
    private var cachedPlain: String? = null

    private fun document(): DocxParser.Document {
        parsed?.let { return it }
        val opened = LocalBook.getBookInputStream(book)
        val result = DocxParser.parse(opened)
        parsed = result
        cachedChapterIndex = -1
        return result
    }

    fun getChapterList(): ArrayList<BookChapter> {
        val doc = document()
        val toc = ArrayList<BookChapter>(doc.chapters.size)
        doc.chapters.forEachIndexed { index, chapter ->
            toc += BookChapter().apply {
                title = chapter.title
                wordCount = StringUtils.wordCountFormat(chapter.wordCount)
                bookUrl = book.bookUrl
                this.index = index
                url = MD5Utils.md5Encode16(book.originName + index + chapter.title)
                tocLevel = (chapter.headingLevel - 1).coerceAtLeast(0)
            }
        }
        book.wordCount = StringUtils.wordCountFormat(doc.chapters.sumOf { it.wordCount })
        book.upKind()
        return toc
    }

    fun getContent(chapter: BookChapter): String = converted(chapter).second

    fun getPresentation(chapter: BookChapter): ReaderLocalPresentation? =
        ReaderLocalPresentationResolver.resolve(converted(chapter).first)

    /** 同一章的 HTML 与纯文本必须来自同一次转换，两条通道才能绑定。 */
    private fun converted(chapter: BookChapter): Pair<String, String> {
        if (cachedChapterIndex == chapter.index && cachedHtml != null && cachedPlain != null) {
            return cachedHtml!! to cachedPlain!!
        }
        val html = document().chapters.getOrNull(chapter.index)?.html.orEmpty()
        val plain = LocalBookSemanticHtml.plainText(html)
        cachedChapterIndex = chapter.index
        cachedHtml = html
        cachedPlain = plain
        return html to plain
    }

    fun upBookInfo() {
        val doc = document()
        doc.title?.takeIf { it.isNotBlank() }?.let { book.name = it }
        doc.author?.takeIf { it.isNotBlank() }?.let { book.author = it }
        if (book.intro.isNullOrBlank()) {
            val first = doc.chapters.firstOrNull()?.html.orEmpty()
            val intro = LocalBookSemanticHtml.plainText(first).trim()
            if (intro.isNotEmpty()) book.intro = intro.take(500)
        }
    }
}
