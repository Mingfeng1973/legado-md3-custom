package io.legado.app.model.localBook

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxParserTest {

    private fun sample(): DocxParser.Document =
        javaClass.getResourceAsStream("/reader/docx/sample.docx")!!.use { DocxParser.parse(it) }

    @Test
    fun splitsChaptersByHeadingStylesAndOutlineLevels() {
        val doc = sample()
        assertEquals("阅读器 Word 支持测试文档", doc.title)
        assertEquals("legado test", doc.author)
        assertEquals(listOf("前言", "第一章 起步", "第一节 细节", "第二章 收尾"), doc.chapters.map { it.title })
        assertEquals(listOf(0, 1, 2, 1), doc.chapters.map { it.headingLevel })
        assertTrue(doc.chapters.all { it.wordCount > 0 })
        // 标题行不重复进入章节正文
        assertFalse(doc.chapters[1].html.contains("第一章 起步"))
        assertFalse(doc.chapters[2].html.contains("第一节 细节"))
    }

    @Test
    fun convertsInlineFormattingListsTableLinksAndImages() {
        val body = sample().chapters[1].html
        assertTrue(body.contains("<u><em><strong>加粗斜体下划线</strong></em></u>"))
        assertTrue(body.contains("&lt;tag&gt; &amp; &quot;引号&quot;"))
        assertTrue(body.contains("<sup>2</sup>"))
        assertTrue(body.contains("<br/>"))
        assertTrue(body.contains("<span id=\"chap1\"></span>"))
        assertTrue(body.contains("<img src=\"word/media/image1.png\" alt=\"示例插图\" width=\"100\" height=\"100\"/>"))
        assertTrue(body.contains("<ul><li>无序条目一</li><li>无序条目二</li></ul>"))
        assertTrue(body.contains("<ol><li>有序条目一</li></ol>"))
        assertFalse(body.contains("已删除文字"))
        assertFalse(body.contains("w:"))

        val section = sample().chapters[2].html
        assertTrue(section.contains("<h3>三级标题留在章内</h3>"))
        assertTrue(section.contains("<a href=\"https://example.com/docs\">参考文档</a>"))
        assertTrue(section.contains("<a href=\"#chap1\">回到章首</a>"))
        // 危险协议链接降级为纯文本，不产出可点击 <a>
        assertFalse(section.contains("javascript:"))
        assertTrue(section.contains("<table><tr><td>列一</td><td>列二</td></tr>"))
    }

    @Test
    fun extractsEmbeddedImageBytesAndRejectsTraversal() {
        val stream = javaClass.getResourceAsStream("/reader/docx/sample.docx")!!
        val png = stream.use { DocxParser.readImage(it, "word/media/image1.png") }
        assertArrayEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), png!!.take(8).toByteArray())
        assertEquals(70, png.size)
        assertNull(stream.use { DocxParser.readImage(it, "../AndroidManifest.xml") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsLegacyOle2Doc() {
        DocxParser.parse(
            ByteArrayInputStream(
                byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
                    0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte())
            )
        )
    }

    @Test
    fun documentWithoutHeadingsBecomesSingleChapter() {
        val bytes = buildDocx(
            document = """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                <w:body><w:p><w:r><w:t>无标题正文一。</w:t></w:r></w:p>
                <w:p><w:r><w:t>无标题正文二。</w:t></w:r></w:p></w:body></w:document>""",
        )
        val doc = DocxParser.parse(ByteArrayInputStream(bytes))
        assertEquals(1, doc.chapters.size)
        assertEquals("全文", doc.chapters[0].title)
        assertTrue(doc.chapters[0].html.contains("无标题正文一。"))
        assertTrue(doc.chapters[0].html.contains("无标题正文二。"))
    }

    private fun buildDocx(document: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(document.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }
}
