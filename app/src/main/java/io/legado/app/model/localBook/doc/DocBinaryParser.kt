package io.legado.app.model.localBook.doc

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** 解析后的基础段落：text 为已清洗正文，headingLevel 为 1-9（null 表示正文），alignment 为 CSS 对齐关键字。 */
data class DocParagraph(
    val text: String,
    val headingLevel: Int? = null,
    val alignment: String? = null,
)

data class DocDocument(val paragraphs: List<DocParagraph>)

/**
 * Word 97-2003 (.doc) 的纯 Kotlin 解析器，不依赖 Apache POI / java.awt / XML。
 *
 * 支持范围：
 * - OLE2 复合文档（FAT + MiniFAT + Directory）读取 WordDocument / 0Table / 1Table 流；
 * - Word 97-2003 FIB、CLX 片段表（PCD/CP）、UTF-16LE 与压缩 8-bit 正文；
 * - 样式表 STSH（内置 Heading 1-9 / 样式名 / 继承链 / sprmPOutLvl）与段落 PAPX，
 *   识别标题层级和基本段落对齐；
 * - 域代码（\x13..\x14..\x15）只保留显示结果，内嵌图片占位符（\x01）不进入正文；
 * - 逐段输出 [DocParagraph]，供 [DocHtml] 转成阅读器语义 HTML。
 *
 * 明确不支持：Word 6/95、加密文档、修订/批注、图片提取、复杂表格/列表的完整还原。
 */
object DocBinaryParser {

    const val MAX_FILE_BYTES: Int = 64 * 1024 * 1024
    private const val MAX_TEXT_CHARS: Int = 32 * 1024 * 1024
    private const val NIBBLE_FIB_WORD97_MIN = 0x00C1

    private val cp1252: Charset by lazy {
        runCatching { Charset.forName("windows-1252") }.getOrElse { Charsets.ISO_8859_1 }
    }

    private val chineseChapterHeading = Regex(
        "^第\\s*[0-9零一二三四五六七八九十百千万两]+\\s*[章回卷节篇部](?:[\\s:：、.．]+.*)?$"
    )
    private val latinChapterHeading = Regex(
        "^(?:chapter|part|book)\\s+[0-9ivxlcdm]+(?:\\s*[:：.\\-]?\\s+.{0,60})?$",
        RegexOption.IGNORE_CASE
    )
    private val styleHeadingName = Regex(
        "^(?:heading|标题|標題)\\s*([1-9])$",
        RegexOption.IGNORE_CASE
    )

    fun parse(bytes: ByteArray): DocDocument {
        if (bytes.size < 512 || !hasCfbSignature(bytes)) {
            throw DocFormatException("不是有效的 Word 97-2003 (.doc) 文件")
        }
        val cfb = CompoundFile(bytes)
        val word = cfb.openStream("WordDocument")
            ?: throw DocFormatException("缺少 WordDocument 流，无法解析 .doc")
        if (word.size < 0x1AA) {
            throw DocFormatException("Word 文件头不完整")
        }
        if (u16(word, 0) != 0xA5EC) {
            throw DocFormatException("Word 文件头标识无效")
        }
        val nFib = u16(word, 2)
        if (nFib < NIBBLE_FIB_WORD97_MIN) {
            throw DocFormatException("仅支持 Word 97-2003 (.doc)，当前文件版本过旧")
        }
        val flags = u16(word, 10)
        if (flags and 0x0100 != 0) {
            throw DocFormatException("加密的 .doc 文件暂不支持")
        }
        val tableName = if (flags and 0x0200 != 0) "1Table" else "0Table"
        val table = cfb.openStream(tableName) ?: cfb.openStream(
            if (tableName == "1Table") "0Table" else "1Table"
        ) ?: throw DocFormatException("缺少 $tableName 流，无法解析 .doc")
        val cbRgFcLcb = u16(word, 152)
        if (cbRgFcLcb < 34) {
            throw DocFormatException("Word FIB 字段表不完整")
        }
        val ccpText = u32(word, 76)
        if (ccpText > MAX_TEXT_CHARS) {
            throw DocFormatException("Word 正文长度超出支持范围")
        }

        val styles = parseStyles(table, word)

        val pieces = readPieceTable(word, table, ccpText.toInt())
        val text = buildString(ccpText.toInt().coerceAtLeast(0)) {
            for (piece in pieces) {
                val count = piece.cpEnd - piece.cpStart
                if (count <= 0) continue
                val byteCount = if (piece.unicode) count * 2 else count
                val start = piece.fc.toInt()
                if (start < 0 || start + byteCount > word.size) {
                    throw DocFormatException("Word 正文片段越界")
                }
                append(
                    String(
                        word,
                        start,
                        byteCount,
                        if (piece.unicode) Charsets.UTF_16LE else cp1252
                    )
                )
            }
        }

        val papxEntries = readPapxEntries(word, table)
        val paragraphs = readParagraphs(text, pieces, papxEntries, styles)
        if (paragraphs.none { it.headingLevel != null }) {
            return DocDocument(applyChapterHeuristics(paragraphs))
        }
        return DocDocument(paragraphs)
    }

    private fun hasCfbSignature(bytes: ByteArray): Boolean {
        val sig = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()
        )
        for (i in sig.indices) if (bytes[i] != sig[i]) return false
        return true
    }

    private data class Piece(
        val cpStart: Int,
        val cpEnd: Int,
        val fc: Long,
        val unicode: Boolean,
    )

    private fun readPieceTable(
        word: ByteArray,
        table: ByteArray,
        ccpText: Int,
    ): List<Piece> {
        val fcClx = u32(word, FIB_FC_OFFSET + CLX_PAIR_INDEX * 8)
        val lcbClx = u32(word, FIB_FC_OFFSET + CLX_PAIR_INDEX * 8 + 4)
        if (lcbClx <= 0 || fcClx < 0 || fcClx + lcbClx > table.size.toLong()) {
            throw DocFormatException("Word 正文片段表缺失或越界")
        }
        var pos = fcClx.toInt()
        val end = (fcClx + lcbClx).toInt()
        var plc: ByteArray? = null
        while (pos < end) {
            when (u8(table, pos)) {
                0x01 -> {
                    if (pos + 3 > end) break
                    val cb = u16(table, pos + 1)
                    pos += 3 + cb
                }

                0x02 -> {
                    if (pos + 5 > end) break
                    val lcb = u32(table, pos + 1)
                    if (lcb >= 4 && pos + 5 + lcb <= table.size.toLong()) {
                        plc = table.copyOfRange(pos + 5, (pos + 5 + lcb).toInt())
                    }
                    pos = end
                }

                else -> break
            }
        }
        val pcdt = plc ?: throw DocFormatException("Word 正文片段表格式无效")
        val pieceCount = ((pcdt.size - 4) / 12)
        if (pieceCount <= 0) return emptyList()
        val pieces = ArrayList<Piece>(pieceCount)
        for (i in 0 until pieceCount) {
            val cpStart = u32(pcdt, i * 4)
            val cpEnd = u32(pcdt, (i + 1) * 4)
            val pcdOffset = (pieceCount + 1) * 4 + i * 8
            if (pcdOffset + 8 > pcdt.size) break
            val rawFc = u32(pcdt, pcdOffset + 2)
            val compressed = rawFc and 0x40000000L != 0L
            val fc = if (compressed) {
                (rawFc and 0x3FFFFFFFL) / 2
            } else {
                rawFc and 0x3FFFFFFFL
            }
            if (cpStart >= ccpText) continue
            val clippedEnd = minOf(cpEnd, ccpText.toLong())
            if (clippedEnd <= cpStart) continue
            if (cpStart > Int.MAX_VALUE || clippedEnd > Int.MAX_VALUE) continue
            pieces.add(
                Piece(
                    cpStart = cpStart.toInt(),
                    cpEnd = clippedEnd.toInt(),
                    fc = fc,
                    unicode = !compressed,
                )
            )
        }
        return pieces
    }

    private data class PapEntry(
        val fcStart: Long,
        val fcEnd: Long,
        val istd: Int,
        val outlineRaw: Int?,
        val alignment: String?,
    )

    private fun readPapxEntries(
        word: ByteArray,
        table: ByteArray,
    ): List<PapEntry> {
        val fcPlcf = u32(word, FIB_FC_OFFSET + PAPX_PAIR_INDEX * 8)
        val lcbPlcf = u32(word, FIB_FC_OFFSET + PAPX_PAIR_INDEX * 8 + 4)
        if (lcbPlcf < 4 || fcPlcf < 0 || fcPlcf + lcbPlcf > table.size.toLong()) return emptyList()
        val count = ((lcbPlcf - 4) / 8).toInt()
        if (count <= 0 || count > 200_000) return emptyList()
        val entries = ArrayList<PapEntry>(count * 4)
        val plcStart = fcPlcf.toInt()
        val pageArrayStart = plcStart + (count + 1) * 4
        for (i in 0 until count) {
            val pageNum = u32(table, pageArrayStart + i * 4)
            val fkpOffset = pageNum * 512
            if (fkpOffset < 0 || fkpOffset + 512 > word.size.toLong()) continue
            val fkp = fkpOffset.toInt()
            val crun = u8(word, fkp + 511)
            if (crun <= 0) continue
            if ((crun + 1) * 4 + crun * 13 > 511) continue
            for (x in 0 until crun) {
                val fcStart = u32(word, fkp + x * 4)
                val fcEnd = u32(word, fkp + (x + 1) * 4)
                val bx = u8(word, fkp + (crun + 1) * 4 + x * 13)
                val papxOffset = fkp + bx * 2
                if (papxOffset < fkp || papxOffset + 1 >= fkp + 512) continue
                val first = u8(word, papxOffset)
                val grpStart: Int
                val grpLen: Int
                if (first == 0) {
                    if (papxOffset + 1 >= word.size) continue
                    grpLen = u8(word, papxOffset + 1) * 2
                    grpStart = papxOffset + 2
                } else {
                    grpLen = first * 2 - 1
                    grpStart = papxOffset + 1
                }
                if (grpLen <= 0 || grpStart + grpLen > word.size) continue
                if (grpStart + grpLen > fkp + 512) continue
                val info = parsePapx(word, grpStart, grpStart + grpLen)
                entries.add(
                    PapEntry(
                        fcStart = fcStart,
                        fcEnd = fcEnd,
                        istd = info.istd,
                        outlineRaw = info.outlineRaw,
                        alignment = info.alignment,
                    )
                )
            }
        }
        entries.sortBy { it.fcStart }
        return entries
    }

    private data class PapxInfo(
        val istd: Int,
        val outlineRaw: Int?,
        val alignment: String?,
    )

    private fun parsePapx(data: ByteArray, start: Int, end: Int): PapxInfo {
        val len = end - start
        if (len <= 0) return PapxInfo(0, null, null)
        val istd = if (len == 1) u8(data, start) else u16(data, start)
        var outlineRaw: Int? = null
        var alignment: String? = null
        if (len > 2) {
            forEachSprm(data, start + 2, end) { op, operandStart, operandLen ->
                when (op) {
                    SPRM_OUTLINE_LEVEL -> if (operandLen >= 1) {
                        outlineRaw = u8(data, operandStart)
                    }

                    SPRM_PARAGRAPH_JC -> if (operandLen >= 1) {
                        alignment = when (u8(data, operandStart)) {
                            1 -> "center"
                            2 -> "right"
                            3 -> "justify"
                            else -> null
                        }
                    }
                }
            }
        }
        return PapxInfo(istd, outlineRaw, alignment)
    }

    private inline fun forEachSprm(
        data: ByteArray,
        start: Int,
        end: Int,
        action: (op: Int, operandStart: Int, operandLen: Int) -> Unit,
    ) {
        var i = start
        while (i + 2 <= end) {
            val op = u16(data, i)
            i += 2
            val spra = (op ushr 13) and 7
            val operandLen: Int
            when (spra) {
                0, 1 -> operandLen = 1
                2, 4, 5 -> operandLen = 2
                3 -> operandLen = 4
                7 -> operandLen = 3
                6 -> {
                    if (op == SPRM_LONG_TABLE || op == SPRM_LONG_PARAGRAPH) {
                        if (i + 2 > end) break
                        operandLen = u16(data, i)
                        i += 2
                    } else {
                        if (i + 1 > end) break
                        operandLen = u8(data, i)
                        i += 1
                    }
                }

                else -> break
            }
            if (operandLen < 0 || i + operandLen > end) break
            action(op, i, operandLen)
            i += operandLen
        }
    }

    private data class StyleDef(
        val name: String,
        val sti: Int,
        val stk: Int,
        val base: Int,
        val papx: ByteArray,
        val outlineRaw: Int?,
    )

    private class StyleSheet(private val styles: List<StyleDef?>) {
        private val cache = IntArray(styles.size) { UNKNOWN }

        fun headingLevel(istd: Int): Int? {
            if (istd < 0 || istd >= styles.size) return null
            val cached = cache[istd]
            if (cached != UNKNOWN) return if (cached == NONE) null else cached
            cache[istd] = IN_PROGRESS
            val level = resolve(istd)
            cache[istd] = level ?: NONE
            return level
        }

        private fun resolve(istd: Int): Int? {
            val style = styles.getOrNull(istd) ?: return null
            style.outlineRaw?.let { return outlineToHeading(it) }
            if (style.sti in 1..9) return style.sti
            styleHeadingName.find(style.name.trim())?.let { match ->
                match.groupValues.getOrNull(1)?.toIntOrNull()?.let { return it }
            }
            if (style.stk != 1) return null
            if (style.base !in styles.indices || style.base == istd) return null
            if (cache.getOrNull(style.base) == IN_PROGRESS) return null
            return headingLevel(style.base)
        }

        companion object {
            private const val UNKNOWN = -2
            private const val NONE = -1
            private const val IN_PROGRESS = -3
            val EMPTY = StyleSheet(emptyList())
        }
    }

    private fun parseStyles(table: ByteArray, word: ByteArray): StyleSheet {
        // Pair 0 是 fcStshfOrig；Word 实际使用的样式表在 pair 1 (fcStshf)。
        val stshPair = FIB_FC_OFFSET + 1 * 8
        val fcStsh = u32(word, stshPair)
        val lcbStsh = u32(word, stshPair + 4)
        if (lcbStsh < 20 || fcStsh < 0 || fcStsh + lcbStsh > table.size.toLong()) {
            return StyleSheet.EMPTY
        }
        val start = fcStsh.toInt()
        val end = (fcStsh + lcbStsh).toInt()
        val cbStshi = u16(table, start)
        val cstd = u16(table, start + 2)
        val cbBase = u16(table, start + 4)
        var pos = start + 2 + cbStshi
        val styles = ArrayList<StyleDef?>(cstd)
        for (i in 0 until cstd) {
            if (pos + 2 > end) break
            val cbStd = u16(table, pos)
            pos += 2
            if (cbStd == 0) {
                styles.add(null)
                continue
            }
            if (cbStd < 10 || pos + cbStd > end) {
                styles.add(null)
                pos += cbStd.coerceAtLeast(0)
                continue
            }
            val info1 = u16(table, pos)
            val info2 = u16(table, pos + 2)
            val info3 = u16(table, pos + 4)
            val sti = info1 and 0x0FFF
            val stk = info2 and 0x000F
            val base = (info2 ushr 4) and 0x0FFF
            val cupx = info3 and 0x000F
            val nameOffset = if (cbBase in 10..cbStd) cbBase else 10
            var name = ""
            if (nameOffset + 2 <= cbStd) {
                val cch = u16(table, pos + nameOffset)
                val nameBytes = cch * 2
                if (nameOffset + 2 + nameBytes <= cbStd) {
                    name = String(table, pos + nameOffset + 2, nameBytes, Charsets.UTF_16LE)
                }
            }
            val upxStart = nameOffset + 2 + (if (name.isEmpty()) 0 else (name.length * 2)) + 2
            var p = pos + upxStart
            val stdEnd = pos + cbStd
            var papx = ByteArray(0)
            for (u in 0 until cupx) {
                if (p + 2 > stdEnd) break
                val upxSize = u16(table, p)
                p += 2
                if (upxSize < 0 || p + upxSize > stdEnd) break
                if (u == 0 && stk == 1) {
                    papx = table.copyOfRange(p, p + upxSize)
                }
                p += upxSize + (upxSize and 1)
            }
            val outlineRaw = if (papx.size > 2) {
                parsePapx(papx, 0, papx.size).outlineRaw
            } else null
            styles.add(StyleDef(name, sti, stk, base, papx, outlineRaw))
            pos = stdEnd
        }
        return StyleSheet(styles)
    }

    private fun outlineToHeading(raw: Int): Int? {
        return if (raw in 0..8) raw + 1 else null
    }

    private fun readParagraphs(
        text: String,
        pieces: List<Piece>,
        papxEntries: List<PapEntry>,
        styles: StyleSheet,
    ): List<DocParagraph> {
        val paragraphs = ArrayList<DocParagraph>()
        val buffer = StringBuilder()
        val fieldStack = ArrayList<Boolean>()
        var cp = 0

        fun flush(markCp: Int?) {
            val raw = buffer.toString().trim()
            buffer.setLength(0)
            if (raw.isEmpty()) return
            val pap = if (markCp != null) {
                val fc = fcAt(pieces, markCp)
                if (fc != null) findPap(fc, papxEntries) else null
            } else null
            val headingLevel = when {
                pap?.outlineRaw != null -> outlineToHeading(pap.outlineRaw)
                else -> styles.headingLevel(pap?.istd ?: 0)
            }
            paragraphs.add(
                DocParagraph(
                    text = raw,
                    headingLevel = headingLevel,
                    alignment = pap?.alignment,
                )
            )
        }

        while (cp < text.length) {
            val ch = text[cp]
            when (ch.code) {
                0x13 -> fieldStack.add(false)
                0x14 -> if (fieldStack.isNotEmpty()) fieldStack[fieldStack.lastIndex] = true
                0x15 -> if (fieldStack.isNotEmpty()) fieldStack.removeAt(fieldStack.lastIndex)
                else -> {
                    if (fieldStack.isNotEmpty() && fieldStack.any { !it }) {
                        cp++
                        continue
                    }
                    when (ch.code) {
                        0x0D, 0x0C, 0x07 -> flush(cp)
                        0x0B -> buffer.append('\n')
                        0x01, 0x02, 0x03, 0x04, 0x05, 0x08, 0x1F -> Unit
                        0x09, 0x00A0 -> buffer.append(' ')
                        else -> if (ch.code >= 0x20 && ch != '\uFFFC') buffer.append(ch)
                    }
                }
            }
            cp++
        }
        flush(null)
        return paragraphs
    }

    private fun fcAt(pieces: List<Piece>, cp: Int): Long? {
        var lo = 0
        var hi = pieces.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val piece = pieces[mid]
            when {
                cp < piece.cpStart -> hi = mid - 1
                cp >= piece.cpEnd -> lo = mid + 1
                else -> {
                    val step = if (piece.unicode) 2L else 1L
                    return piece.fc + (cp - piece.cpStart) * step
                }
            }
        }
        return null
    }

    private fun findPap(fc: Long, entries: List<PapEntry>): PapEntry? {
        if (entries.isEmpty()) return null
        var lo = 0
        var hi = entries.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val entry = entries[mid]
            when {
                fc < entry.fcStart -> hi = mid - 1
                fc >= entry.fcEnd -> lo = mid + 1
                else -> return entry
            }
        }
        return entries.getOrNull(lo.coerceIn(0, entries.lastIndex))
            ?: entries.getOrNull((lo - 1).coerceIn(0, entries.lastIndex))
    }

    private fun applyChapterHeuristics(paragraphs: List<DocParagraph>): List<DocParagraph> {
        var matched = 0
        val result = paragraphs.map { paragraph ->
            val text = paragraph.text
            if (paragraph.headingLevel == null && text.length in 1..80 &&
                (chineseChapterHeading.matches(text) || latinChapterHeading.matches(text))
            ) {
                matched++
                paragraph.copy(headingLevel = 1)
            } else paragraph
        }
        return if (matched > 0) result else paragraphs
    }

    /** MS-DOC Word 97 FIB / SPRM 结构偏移常量。 */
    private const val FIB_FC_OFFSET = 154
    private const val CLX_PAIR_INDEX = 33
    private const val PAPX_PAIR_INDEX = 13
    private const val SPRM_OUTLINE_LEVEL = 0x2640
    private const val SPRM_PARAGRAPH_JC = 0x2403
    private const val SPRM_LONG_TABLE = 0xD608
    private const val SPRM_LONG_PARAGRAPH = 0xC615

    private fun u8(data: ByteArray, offset: Int): Int = data[offset].toInt() and 0xFF

    private fun u16(data: ByteArray, offset: Int): Int =
        u8(data, offset) or (u8(data, offset + 1) shl 8)

    private fun u32(data: ByteArray, offset: Int): Long =
        (u8(data, offset).toLong()) or
            (u8(data, offset + 1).toLong() shl 8) or
            (u8(data, offset + 2).toLong() shl 16) or
            (u8(data, offset + 3).toLong() shl 24)

    private class CompoundFile(private val data: ByteArray) {
        private val sectorSize: Int
        private val miniSectorSize: Int
        private val miniCutoff: Long
        private val fat: LongArray
        private val miniFat: LongArray
        private val miniStream: ByteArray
        private val entries: List<DirEntry>

        private data class DirEntry(
            val name: String,
            val type: Int,
            val startSector: Long,
            val size: Long,
        )

        init {
            val sectorShift = u16(data, 30)
            val miniShift = u16(data, 32)
            if (sectorShift !in 9..12 || miniShift !in 3..6) {
                throw DocFormatException("OLE2 扇区大小无效")
            }
            sectorSize = 1 shl sectorShift
            miniSectorSize = 1 shl miniShift
            miniCutoff = u32(data, 56)
            if (miniCutoff <= 0) throw DocFormatException("OLE2 MiniFAT 阈值无效")

            val numFat = u32(data, 44)
            if (numFat <= 0 || numFat > data.size / sectorSize) {
                throw DocFormatException("OLE2 FAT 数量无效")
            }
            val firstDir = u32(data, 48)
            val miniFatStart = u32(data, 60)
            val numMiniFat = u32(data, 64)
            val difatStart = u32(data, 68)
            val numDifat = u32(data, 72)

            val difat = ArrayList<Long>(numFat.toInt() + 16)
            for (i in 0 until 109) {
                difat.add(u32(data, 76 + i * 4))
            }
            var difatSector = difatStart
            var difatSeen = 0
            while (difatSector != END_OF_CHAIN && difatSector != FREE_SECT &&
                difatSeen < numDifat && difatSeen < 10_000
            ) {
                val sector = sectorBytes(difatSector)
                val perSector = sectorSize / 4
                for (i in 0 until perSector - 1) {
                    difat.add(u32(sector, i * 4))
                }
                difatSector = u32(sector, (perSector - 1) * 4)
                difatSeen++
            }
            if (difat.size < numFat) throw DocFormatException("OLE2 DIFAT 不完整")
            val fatList = ArrayList<Long>(sectorSize / 4 * numFat.toInt())
            for (i in 0 until numFat.toInt()) {
                val sector = sectorBytes(difat[i])
                val perSector = sectorSize / 4
                for (j in 0 until perSector) {
                    fatList.add(u32(sector, j * 4))
                }
            }
            fat = fatList.toLongArray()

            val miniFatList = ArrayList<Long>()
            if (miniFatStart != END_OF_CHAIN && miniFatStart != FREE_SECT && numMiniFat > 0) {
                var sid = miniFatStart
                var seen = 0
                val limit = minOf(numMiniFat, 100_000L)
                while (sid != END_OF_CHAIN && sid != FREE_SECT && seen < limit) {
                    val sector = sectorBytes(sid)
                    val perSector = (sectorSize / 4).toLong()
                    for (j in 0 until perSector.toInt()) {
                        miniFatList.add(u32(sector, j * 4))
                    }
                    sid = nextSector(sid, fat)
                    seen++
                }
            }
            miniFat = miniFatList.toLongArray()

            val dirBytes = readChain(firstDir, fat, sectorSize, MAX_FILE_BYTES.toLong())
            val list = ArrayList<DirEntry>()
            var offset = 0
            while (offset + 128 <= dirBytes.size) {
                val e = dirBytes
                val nameLen = u16(e, offset + 64)
                val type = u8(e, offset + 66)
                if (type != 0 && nameLen >= 2 && nameLen <= 64) {
                    val chars = (nameLen - 2) / 2
                    val name = String(e, offset, chars * 2, Charsets.UTF_16LE)
                    val start = u32(e, offset + 116)
                    val sizeLow = u32(e, offset + 120)
                    val sizeHigh = u32(e, offset + 124)
                    val size = if (sizeHigh == 0L) sizeLow else MAX_FILE_BYTES.toLong() + 1
                    list.add(DirEntry(name, type, start, size))
                }
                offset += 128
            }
            entries = list
            val root = entries.firstOrNull { it.type == 5 }
            miniStream = if (root != null && root.startSector != END_OF_CHAIN &&
                root.startSector != FREE_SECT && root.size in 1..MAX_FILE_BYTES.toLong()
            ) {
                readChain(root.startSector, fat, sectorSize, root.size)
            } else ByteArray(0)
        }

        fun openStream(name: String): ByteArray? {
            val entry = entries.firstOrNull { it.type == 2 && it.name == name }
                ?: entries.firstOrNull { it.type == 2 && it.name.equals(name, ignoreCase = true) }
                ?: return null
            if (entry.size <= 0 || entry.size > MAX_FILE_BYTES) return ByteArray(0)
            return if (entry.size < miniCutoff) {
                readMiniChain(entry.startSector, entry.size.toInt())
            } else {
                readChain(entry.startSector, fat, sectorSize, entry.size)
            }
        }

        private fun sectorBytes(sid: Long): ByteArray {
            if (sid < 0 || sid > Int.MAX_VALUE) throw DocFormatException("OLE2 扇区编号无效")
            val start = (sid + 1) * sectorSize.toLong()
            if (start < 0 || start + sectorSize > data.size.toLong()) {
                throw DocFormatException("OLE2 扇区越界")
            }
            return data.copyOfRange(start.toInt(), (start + sectorSize).toInt())
        }

        private fun nextSector(sid: Long, table: LongArray): Long {
            if (sid < 0 || sid >= table.size) return END_OF_CHAIN
            return table[sid.toInt()]
        }

        private fun readChain(
            startSector: Long,
            table: LongArray,
            sectorSize: Int,
            maxBytes: Long,
        ): ByteArray {
            if (startSector == END_OF_CHAIN || startSector == FREE_SECT) return ByteArray(0)
            val cap = minOf(maxBytes, MAX_FILE_BYTES.toLong()).toInt()
            if (cap <= 0) return ByteArray(0)
            val out = ByteArrayOutputStream(minOf(cap, 1 shl 20))
            var sid = startSector
            var seen = 0
            val maxSteps = table.size + 1
            while (sid != END_OF_CHAIN && sid != FREE_SECT) {
                if (seen++ > maxSteps) throw DocFormatException("OLE2 扇区链存在循环")
                val unit = sectorBytes(sid)
                val remaining = cap - out.size()
                if (remaining <= 0) break
                val take = minOf(unit.size, remaining)
                out.write(unit, 0, take)
                if (maxBytes <= MAX_FILE_BYTES && out.size() >= maxBytes.toInt()) break
                sid = nextSector(sid, table)
            }
            val bytes = out.toByteArray()
            return if (maxBytes in 0..bytes.size.toLong()) {
                if (bytes.size > maxBytes.toInt()) bytes.copyOf(maxBytes.toInt()) else bytes
            } else bytes
        }

        private fun readMiniChain(startSector: Long, expectedSize: Int): ByteArray {
            if (startSector == END_OF_CHAIN || startSector == FREE_SECT) return ByteArray(0)
            val out = ByteArrayOutputStream(expectedSize)
            var sid = startSector
            var seen = 0
            val maxSteps = miniFat.size + 1
            while (sid != END_OF_CHAIN && sid != FREE_SECT) {
                if (seen++ > maxSteps) throw DocFormatException("OLE2 MiniFAT 链存在循环")
                val off = sid * miniSectorSize
                if (sid < 0 || off < 0 || off + miniSectorSize > miniStream.size.toLong()) {
                    throw DocFormatException("OLE2 MiniFAT 扇区越界")
                }
                val take = minOf(miniSectorSize, expectedSize - out.size())
                if (take <= 0) break
                out.write(miniStream, off.toInt(), take)
                sid = nextSector(sid, miniFat)
            }
            return out.toByteArray()
        }

        companion object {
            private const val END_OF_CHAIN = 0xFFFFFFFEL
            private const val FREE_SECT = 0xFFFFFFFFL
        }
    }
}

class DocFormatException(message: String) : Exception(message)