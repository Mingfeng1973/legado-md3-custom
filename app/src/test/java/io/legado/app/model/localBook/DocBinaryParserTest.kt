package io.legado.app.model.localBook

import io.legado.app.help.book.isDoc
import io.legado.app.model.localBook.doc.DocBinaryParser
import io.legado.app.model.localBook.doc.DocFormatException
import io.legado.app.model.localBook.doc.DocHtml
import io.legado.app.data.entities.Book
import io.legado.app.constant.BookType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DocBinaryParserTest {

    private fun resource(name: String): ByteArray {
        val stream = javaClass.getResourceAsStream("/doc/$name")
            ?: error("missing test fixture /doc/$name")
        return stream.use { it.readBytes() }
    }

    @Test
    fun parsesStyledHeadingsAndParagraphs() {
        val doc = DocBinaryParser.parse(resource("headings.doc"))
        val headings = doc.paragraphs
            .filter { it.headingLevel != null }
            .map { it.text to it.headingLevel }
        assertEquals(
            listOf(
                "第一章 启程" to 1,
                "第一节 细节" to 2,
                "小节标题不拆章" to 3,
                "第二章 归途" to 1,
            ),
            headings
        )
        assertTrue(doc.paragraphs.any { it.text == "这是第一段正文，包含中文与 English text。" })
        assertTrue(doc.paragraphs.any { it.text.contains("特殊字符 & <tag>") })
        assertTrue(doc.paragraphs.any { it.text.contains("细节正文第二段") && it.text.contains("\n") })
        assertFalse(doc.paragraphs.any { it.text.contains('\r') || it.text.contains('\u0007') })
    }

    @Test
    fun splitsChaptersOnTopLevelHeadingsAndRendersHtml() {
        val doc = DocBinaryParser.parse(resource("headings.doc"))
        val chapters = DocHtml.splitChapters(doc.paragraphs)
        assertEquals(
            listOf("第一章 启程", "第一节 细节", "第二章 归途"),
            chapters.map { it.title }
        )
        assertTrue(chapters.all { it.startsWithHeading })

        val firstHtml = DocHtml.html(chapters[0].paragraphs)
        assertTrue(firstHtml.contains("<p>这是第一段正文"))
        assertTrue(firstHtml.contains("&amp; &lt;tag&gt;"))
        assertFalse(firstHtml.contains("第一章 启程"))

        val secondHtml = DocHtml.html(chapters[1].paragraphs)
        assertTrue(secondHtml.contains("<h3>小节标题不拆章</h3>"))
        assertTrue(secondHtml.contains("<p>小节正文。</p>"))
        assertTrue(secondHtml.contains("<br/>"))
        assertFalse(secondHtml.contains("<h2>"))
    }

    @Test
    fun plainDocumentWithoutHeadingsBecomesSingleChapter() {
        val doc = DocBinaryParser.parse(resource("plain.doc"))
        assertTrue(doc.paragraphs.all { it.headingLevel == null })
        val chapters = DocHtml.splitChapters(doc.paragraphs)
        assertEquals(1, chapters.size)
        assertEquals("全文", chapters.single().title)
        val html = DocHtml.html(chapters.single().paragraphs)
        assertTrue(html.contains("<p>普通文档第一段"))
        assertTrue(html.contains("&amp; &lt; &gt;"))
        assertTrue(html.contains("English text for fallback"))
    }

    @Test
    fun chapterHeuristicOnlyAppliesWhenNoWordHeadingStylesExist() {
        val doc = DocBinaryParser.parse(resource("heuristic.doc"))
        val chapters = DocHtml.splitChapters(doc.paragraphs)
        assertEquals(listOf("前言", "第一章 启程", "第二章 归途"), chapters.map { it.title })
        assertTrue(chapters[0].paragraphs.single().text.contains("序言内容"))
        assertTrue(chapters[1].paragraphs.single().text.contains("启程正文"))
        assertTrue(chapters[2].paragraphs.single().text.contains("归途正文"))
    }

    @Test
    fun stripsFieldInstructionsPicturePlaceholdersAndFlattensTableCells() {
        val doc = DocBinaryParser.parse(resource("complex.doc"))
        val text = doc.paragraphs.joinToString("\n") { it.text }
        assertTrue(text.contains("示例链接"))
        assertTrue(text.contains("获取更多内容"))
        assertFalse(text.contains("HYPERLINK"))
        assertFalse(text.contains("INCLUDEPICTURE"))
        assertFalse(text.contains("file:///"))
        assertTrue(text.contains("单元格甲"))
        assertTrue(text.contains("单元格乙"))
        assertTrue(text.contains("单元格丙"))
        assertTrue(text.contains("单元格丁"))
        assertTrue(text.contains("图片前文字"))
        assertTrue(text.contains("图片后文字"))
        assertFalse(doc.paragraphs.any { p -> p.text.any { it.code < 0x20 && it != '\n' } })
        val chapters = DocHtml.splitChapters(doc.paragraphs)
        assertEquals("复杂文档", chapters.first().title)
    }

    @Test
    fun rejectsInvalidAndTruncatedFilesWithoutThrowingOob() {
        try {
            DocBinaryParser.parse(ByteArray(600))
            fail("expected DocFormatException")
        } catch (_: DocFormatException) {
        }
        val valid = resource("plain.doc")
        try {
            DocBinaryParser.parse(valid.copyOf(1024))
            fail("expected DocFormatException")
        } catch (_: Exception) {
        }
    }

    @Test
    fun readsCompressedEightBitTextPieces() {
        val doc = DocBinaryParser.parse(resource("compressed.doc"))
        assertEquals("Chapter One", doc.paragraphs.first().text)
        assertEquals(1, doc.paragraphs.first().headingLevel)
        assertEquals("Hello plain ASCII world.", doc.paragraphs[1].text)
    }

    @Test
    fun mapsBasicParagraphAlignment() {
        val doc = DocBinaryParser.parse(resource("centered.doc"))
        assertEquals(listOf("center", "right", null), doc.paragraphs.map { it.alignment })
        val html = DocHtml.html(doc.paragraphs)
        assertTrue(html.contains("<p style=\"text-align:center\">居中段落</p>"))
        assertTrue(html.contains("<p style=\"text-align:right\">右对齐段落</p>"))
        assertTrue(html.contains("<p>普通段落</p>"))
    }

    @Test
    fun docExtensionIsRecognizedAndHtmlEscapesDangerousMarkup() {
        val localDoc = Book(
            type = BookType.text or BookType.local,
            originName = "旧稿.DOC",
        )
        assertTrue(localDoc.isDoc)
        val html = DocHtml.html(
            listOf(
                io.legado.app.model.localBook.doc.DocParagraph(
                    text = "<script>alert(1)</script>",
                    alignment = "center",
                )
            )
        )
        assertEquals(
            "<p style=\"text-align:center\">&lt;script&gt;alert(1)&lt;/script&gt;</p>",
            html
        )
    }
}