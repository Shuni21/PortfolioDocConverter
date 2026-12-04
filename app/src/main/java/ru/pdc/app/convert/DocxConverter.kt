package ru.pdc.app.convert

import com.itextpdf.io.font.FontProgramFactory
import com.itextpdf.io.font.PdfEncodings
import com.itextpdf.io.image.ImageDataFactory
import com.itextpdf.kernel.colors.Color
import com.itextpdf.kernel.colors.ColorConstants
import com.itextpdf.kernel.colors.DeviceRgb
import com.itextpdf.kernel.font.PdfFont
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.kernel.geom.PageSize
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfWriter
import com.itextpdf.kernel.pdf.WriterProperties
import com.itextpdf.layout.Document
import com.itextpdf.layout.borders.Border
import com.itextpdf.layout.borders.SolidBorder
import com.itextpdf.layout.element.AreaBreak
import com.itextpdf.layout.element.Cell
import com.itextpdf.layout.element.IBlockElement
import com.itextpdf.layout.element.Image
import com.itextpdf.layout.element.Paragraph
import com.itextpdf.layout.element.Tab
import com.itextpdf.layout.element.TabStop
import com.itextpdf.layout.element.Table
import com.itextpdf.layout.element.Text
import com.itextpdf.layout.properties.AreaBreakType
import com.itextpdf.layout.properties.BorderCollapsePropertyValue
import com.itextpdf.layout.properties.HorizontalAlignment
import com.itextpdf.layout.properties.TabAlignment
import com.itextpdf.layout.properties.TextAlignment
import com.itextpdf.layout.properties.Property
import com.itextpdf.layout.properties.UnitValue
import com.itextpdf.layout.properties.VerticalAlignment
import org.apache.poi.xwpf.usermodel.IBodyElement
import org.apache.poi.xwpf.usermodel.LineSpacingRule
import org.apache.poi.xwpf.usermodel.ParagraphAlignment
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.xwpf.usermodel.XWPFPicture
import org.apache.poi.xwpf.usermodel.XWPFParagraph
import org.apache.poi.xwpf.usermodel.XWPFRun
import org.apache.poi.xwpf.usermodel.XWPFSDT
import org.apache.poi.xwpf.usermodel.XWPFStyle
import org.apache.poi.xwpf.usermodel.XWPFStyles
import org.apache.poi.xwpf.usermodel.XWPFTable
import org.apache.poi.xwpf.usermodel.XWPFTableCell
import org.apache.poi.xwpf.usermodel.XWPFTableRow
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBorder
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTOnOff
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr
import java.io.File
import java.math.BigInteger

/**
 * Конвертация DOCX -> PDF полностью офлайн.
 *
 * DOCX читается через Apache POI (XWPF), PDF рисуется через iText layout.
 * Сохраняются шрифты, размеры и цвета, выравнивание, межстрочный интервал,
 * отступы, нумерованные списки, таблицы (включая объединённые ячейки)
 * и встроенные картинки.
 */
class DocxConverter(private val fontDirectory: File = File("/system/fonts")) {

    private val fontCache = HashMap<String, FontChoice>()
    private val pdfFontCache = HashMap<String, PdfFont?>()
    private var fontFiles: List<FontFile>? = null
    private val listCounters = HashMap<String, Int>()

    /** Конвертирует файл [source] формата DOCX в PDF-файл [target]. */
    @JvmOverloads
    fun convert(source: File, target: File, compressionLevel: Int = DEFAULT_COMPRESSION) {
        require(source.exists()) { "Файл не найден: ${source.name}" }
        target.parentFile?.mkdirs()
        listCounters.clear()
        // PdfFont принадлежит своему PdfDocument: переиспользовать шрифты
        // из предыдущего файла нельзя («Pdf indirect object belongs to other
        // PDF document»), поэтому кэш сбрасывается на каждой конвертации.
        pdfFontCache.clear()
        fontCache.clear()

        val docx = XWPFDocument(source.inputStream())
        try {
            val document = openDocument(docx, target, compressionLevel)
            renderBody(docx, docx.bodyElements, DocumentSink(document))
            document.close()
        } finally {
            runCatching { docx.close() }
        }
    }

    // ------------------------------------------------------------------ document

    private fun openDocument(docx: XWPFDocument, target: File, compressionLevel: Int): Document {
        val setup = pageSetup(docx)
        val writer = WriterProperties()
            .setFullCompressionMode(true)
            .setCompressionLevel(compressionLevel.coerceIn(0, 9))
        val pdf = PdfDocument(PdfWriter(target.absolutePath, writer))
        pdf.defaultPageSize = setup.pageSize
        val document = Document(pdf, setup.pageSize)
        document.setMargins(
            setup.margins[0], setup.margins[1], setup.margins[2], setup.margins[3]
        )
        fontFor(null, bold = false, italic = false).font?.let { document.setFont(it) }
        document.setFontSize(DEFAULT_SIZE)
        return document
    }

    private class PageSetup(val pageSize: PageSize, val margins: FloatArray)

    /** Размер страницы и поля (сверху, справа, снизу, слева) в пунктах. */
    private fun pageSetup(docx: XWPFDocument): PageSetup {
        val sect = runCatching { docx.document?.body?.sectPr }.getOrNull()
        val page = sect?.pgSz
        val width = twips(num(page?.w)).takeIf { it > 0f } ?: 595.3f   // A4
        val height = twips(num(page?.h)).takeIf { it > 0f } ?: 841.9f
        val margins = sect?.pgMar
        val top = twips(num(margins?.top)).takeIf { it > 0f } ?: 72f
        val right = twips(num(margins?.right)).takeIf { it > 0f } ?: 54f
        val bottom = twips(num(margins?.bottom)).takeIf { it > 0f } ?: 72f
        val left = twips(num(margins?.left)).takeIf { it > 0f } ?: 54f
        return PageSetup(PageSize(width, height), floatArrayOf(top, right, bottom, left))
    }

    // ------------------------------------------------------------------ sink

    private interface ContentSink {
        fun add(block: IBlockElement)
        fun pageBreak()
    }

    private class DocumentSink(private val document: Document) : ContentSink {
        override fun add(block: IBlockElement) {
            document.add(block)
        }

        override fun pageBreak() {
            document.add(AreaBreak(AreaBreakType.NEXT_PAGE))
        }
    }

    private class CellSink(private val cell: Cell) : ContentSink {
        override fun add(block: IBlockElement) {
            cell.add(block)
        }

        override fun pageBreak() = Unit
    }

    // ------------------------------------------------------------------ body

    private fun renderBody(docx: XWPFDocument, elements: List<IBodyElement>, sink: ContentSink) {
        for (element in elements) {
            when (element) {
                is XWPFParagraph -> renderParagraph(docx, element, sink)
                is XWPFTable -> sink.add(renderTable(docx, element))
                is XWPFSDT -> {
                    val text = element.content?.text
                    if (!text.isNullOrBlank()) sink.add(Paragraph(text))
                }
                else -> Unit
            }
        }
    }

    // ------------------------------------------------------------------ paragraph

    private fun renderParagraph(docx: XWPFDocument, p: XWPFParagraph, sink: ContentSink) {
        if (p.isPageBreak || runContainsPageBreak(p)) sink.pageBreak()

        var current = newParagraph(docx, p)
        var hasContent = false

        listMarker(docx, p)?.let { marker ->
            val style = runStyle(docx, p, null)
            current.add(makeText(marker, style))
            current.add(makeText(" ", style))
            hasContent = true
        }

        for (run in p.runs) {
            val style = runStyle(docx, p, run)
            val raw = run.text() ?: ""
            val parts = raw.split('\n')
            parts.forEachIndexed { index, segment ->
                if (index > 0) {
                    sink.add(current)
                    current = newParagraph(docx, p, continuation = true)
                }
                if (segment.isNotEmpty()) {
                    if (segment.indexOf('\t') >= 0) {
                        addTabbedText(current, segment, style)
                    } else {
                        current.add(makeText(segment, style))
                    }
                    hasContent = true
                }
            }
            for (picture in run.embeddedPictures) {
                val image = pictureImage(picture)
                if (image != null) {
                    current.add(image)
                    hasContent = true
                }
            }
        }

        if (!hasContent) current.add(Text(" "))
        sink.add(current)
    }

    private fun addTabbedText(paragraph: Paragraph, segment: String, style: RunStyle) {
        val pieces = segment.split('\t')
        pieces.forEachIndexed { index, piece ->
            if (index > 0) paragraph.add(Tab())
            if (piece.isNotEmpty()) paragraph.add(makeText(piece, style))
        }
    }

    private fun newParagraph(docx: XWPFDocument, p: XWPFParagraph, continuation: Boolean = false): Paragraph {
        val paragraph = Paragraph()

        when (p.alignment) {
            ParagraphAlignment.LEFT, ParagraphAlignment.START ->
                paragraph.setTextAlignment(TextAlignment.LEFT)
            ParagraphAlignment.CENTER -> paragraph.setTextAlignment(TextAlignment.CENTER)
            ParagraphAlignment.RIGHT, ParagraphAlignment.END ->
                paragraph.setTextAlignment(TextAlignment.RIGHT)
            ParagraphAlignment.BOTH -> paragraph.setTextAlignment(TextAlignment.JUSTIFIED)
            else -> Unit
        }

        val spacing = p.getCTPPr()?.spacing
        val before = twips(num(spacing?.before))
        val after = twips(num(spacing?.after))
        val line = num(spacing?.line)
        when (p.spacingLineRule) {
            LineSpacingRule.AUTO -> {
                if (line > 0 && line != 240) {
                    paragraph.setMultipliedLeading(AUTO_LEADING * line / 240f)
                }
            }
            LineSpacingRule.EXACT, LineSpacingRule.AT_LEAST -> {
                if (line > 0) paragraph.setFixedLeading(line / TWIPS_PER_POINT)
            }
            else -> Unit
        }

        val ind = p.getCTPPr()?.ind
        val left = twips(num(ind?.left))
        val right = twips(num(ind?.right))
        val firstLine = twips(num(ind?.firstLine))
        val hanging = twips(num(ind?.hanging))
        if (left > 0f) paragraph.setMarginLeft(left)
        if (right > 0f) paragraph.setMarginRight(right)
        when {
            hanging > 0f -> paragraph.setFirstLineIndent(-hanging)
            firstLine != 0f -> paragraph.setFirstLineIndent(firstLine)
            else -> Unit
        }

        if (continuation) {
            paragraph.setMargins(0f, 0f, 0f, 0f)
        } else {
            if (before > 0f) paragraph.setMarginTop(before)
            if (after > 0f) paragraph.setMarginBottom(after)
        }

        // Табуляция по умолчанию в Word — каждые 0.5 дюйма.
        val stops = ArrayList<TabStop>()
        var position = DEFAULT_TAB_STEP
        while (position < MAX_TAB_POSITION) {
            stops.add(TabStop(position, TabAlignment.LEFT))
            position += DEFAULT_TAB_STEP
        }
        paragraph.addTabStops(stops)

        return paragraph
    }

    // ------------------------------------------------------------------ run

    private fun runStyle(docx: XWPFDocument, p: XWPFParagraph, run: XWPFRun?): RunStyle {
        val style = RunStyle()
        style.sizePt = DEFAULT_SIZE

        // 1. цепочка стилей абзаца (w:pStyle -> w:basedOn -> ...)
        var styleId = p.style
        var guard = 0
        while (!styleId.isNullOrBlank() && guard++ < MAX_STYLE_DEPTH) {
            val xwpfStyle = findStyle(docx, styleId) ?: break
            applyCtrPr(style, xwpfStyle.ctStyle.rPr)
            styleId = xwpfStyle.ctStyle.basedOn?.`val`
        }

        // 2. свойства самого запуска
        if (run != null) applyCtrPr(style, run.ctr.rPr)

        // 3. подбор системного шрифта под запрошенное семейство/начертание
        val choice = fontFor(style.family, style.bold, style.italic)
        style.font = choice.font
        style.bold = style.bold || choice.simulateBold
        style.italic = style.italic || choice.simulateItalic
        return style
    }

    private fun applyCtrPr(target: RunStyle, rpr: CTRPr?) {
        if (rpr == null) return

        rpr.rFontsList.firstOrNull()?.let { fonts ->
            val family = fonts.ascii ?: fonts.hAnsi
            if (!family.isNullOrBlank()) target.family = family
        }
        rpr.szList.firstOrNull()?.let { size ->
            val halfPoints = num(size.`val`)
            if (halfPoints > 0) target.sizePt = halfPoints / 2f
        }
        rpr.colorList.firstOrNull()?.let { color ->
            rgb(hexColor(color.`val`))?.let { target.color = it }
        }
        rpr.bList.firstOrNull()?.let { onOff(it)?.let { value -> target.bold = value } }
        rpr.iList.firstOrNull()?.let { onOff(it)?.let { value -> target.italic = value } }
        rpr.uList.firstOrNull()?.let { underline ->
            val token = token(underline.`val`)
            if (token != null && token != "none") target.underline = true
        }
        rpr.strikeList.firstOrNull()?.let { onOff(it)?.let { value -> target.strike = value } }
        rpr.highlightList.firstOrNull()?.let { highlight ->
            target.highlight = highlightColor(token(highlight.`val`))
        }
        rpr.vertAlignList.firstOrNull()?.let { align ->
            target.baseline = when (token(align.`val`)) {
                "superscript" -> BASELINE_SUPER
                "subscript" -> BASELINE_SUB
                else -> null
            }
        }
        rpr.capsList.firstOrNull()?.let { onOff(it)?.let { value -> target.caps = value } }
    }

    private fun makeText(value: String, style: RunStyle): Text {
        val shown = if (style.caps) value.uppercase() else value
        val text = Text(shown)
        style.font?.let { text.setFont(it) }
        text.setFontSize(style.sizePt)
        style.color?.let { text.setFontColor(it) }
        if (style.bold) text.setBold()
        if (style.italic) text.setItalic()
        if (style.underline) text.setUnderline()
        if (style.strike) text.setLineThrough()
        style.highlight?.let { text.setBackgroundColor(it) }
        when (style.baseline) {
            BASELINE_SUPER -> text.setTextRise(style.sizePt * SUPERSCRIPT_RISE)
            BASELINE_SUB -> text.setTextRise(-style.sizePt * SUBSCRIPT_RISE)
            else -> Unit
        }
        return text
    }

    // ------------------------------------------------------------------ pictures

    private fun pictureImage(picture: XWPFPicture): Image? {
        val data = picture.pictureData ?: return null
        val bytes = runCatching { data.data }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        val imageData = runCatching { ImageDataFactory.create(bytes) }.getOrNull() ?: return null
        val image = Image(imageData)
        val width = picture.width.toFloat()
        val height = picture.depth.toFloat()
        if (width > 0f && height > 0f) {
            image.setWidth(width)
            image.setHeight(height)
        } else {
            image.setAutoScale(true)
        }
        image.setHorizontalAlignment(HorizontalAlignment.CENTER)
        return image
    }

    // ------------------------------------------------------------------ tables

    private class GridSlot(
        val cell: XWPFTableCell?,
        val col: Int,
        val span: Int,
        var rowSpan: Int,
        val skip: Boolean
    )

    private fun renderTable(docx: XWPFDocument, table: XWPFTable): Table {
        val ctTable = table.ctTbl
        val gridWidths = ctTable.tblGrid?.gridColList.orEmpty().map { twips(num(it.w)) }
        val columnCount = maxOf(
            gridWidths.size,
            table.rows.maxOfOrNull { row -> row.tableCells.sumOf { gridColumnSpan(it) } } ?: 0,
            1
        )

        val percent = if (gridWidths.isNotEmpty() && gridWidths.sum() > 0f) {
            val total = gridWidths.sum()
            val values = FloatArray(columnCount) { index ->
                val width = gridWidths.getOrElse(index) { 0f }
                if (width > 0f) width / total * 100f else 0f
            }
            if (values.none { it > 0f }) values.fill(100f / columnCount)
            values
        } else {
            FloatArray(columnCount) { 100f / columnCount }
        }

        val result = Table(UnitValue.createPercentArray(percent))
        result.setFixedLayout()
        result.useAllAvailableWidth()
        result.setBorderCollapse(BorderCollapsePropertyValue.COLLAPSE)
        result.setHorizontalBorderSpacing(0f)
        result.setVerticalBorderSpacing(0f)

        val tableBorders = ctTable.tblPr?.tblBorders
        val outer = BorderSet(
            top = borderOf(tableBorders?.top),
            bottom = borderOf(tableBorders?.bottom),
            left = borderOf(tableBorders?.left),
            right = borderOf(tableBorders?.right)
        )
        val insideH = borderOf(tableBorders?.insideH) ?: outer.top
        val insideV = borderOf(tableBorders?.insideV) ?: outer.left

        val plan = planGrid(table.rows, columnCount)
        val lastRowIndex = plan.lastIndex
        plan.forEachIndexed { rowIndex, slots ->
            val firstRow = rowIndex == 0
            val lastRow = rowIndex == lastRowIndex
            for (slot in slots) {
                if (slot.skip) continue
                result.addCell(
                    buildCell(
                        docx = docx,
                        slot = slot,
                        columnCount = columnCount,
                        firstColumn = slot.col == 0,
                        lastColumn = slot.col + slot.span >= columnCount,
                        firstRow = firstRow,
                        lastRow = lastRow,
                        outer = outer,
                        insideH = insideH,
                        insideV = insideV
                    )
                )
            }
        }
        return result
    }

    private class BorderSet(val top: Border?, val bottom: Border?, val left: Border?, val right: Border?)

    private fun buildCell(
        docx: XWPFDocument,
        slot: GridSlot,
        columnCount: Int,
        firstColumn: Boolean,
        lastColumn: Boolean,
        firstRow: Boolean,
        lastRow: Boolean,
        outer: BorderSet,
        insideH: Border?,
        insideV: Border?
    ): Cell {
        val cell = Cell(slot.rowSpan, slot.span)
        val source = slot.cell
        val cellBorders = source?.ctTc?.tcPr?.tcBorders

        cell.setBorderTop(borderOf(cellBorders?.top) ?: if (firstRow) outer.top else insideH)
        cell.setBorderBottom(borderOf(cellBorders?.bottom) ?: if (lastRow) outer.bottom else insideH)
        cell.setBorderLeft(borderOf(cellBorders?.left) ?: if (firstColumn) outer.left else insideV)
        cell.setBorderRight(borderOf(cellBorders?.right) ?: if (lastColumn) outer.right else insideV)

        rgb(hexColor(source?.ctTc?.tcPr?.shd?.fill))?.let { cell.setBackgroundColor(it) }

        when (token(source?.ctTc?.tcPr?.vAlign?.`val`)) {
            "center" -> cell.setProperty(Property.VERTICAL_ALIGNMENT, VerticalAlignment.MIDDLE)
            "bottom" -> cell.setProperty(Property.VERTICAL_ALIGNMENT, VerticalAlignment.BOTTOM)
            "top", "both" -> cell.setProperty(Property.VERTICAL_ALIGNMENT, VerticalAlignment.TOP)
            else -> Unit
        }

        cell.setPaddingLeft(CELL_PADDING)
        cell.setPaddingRight(CELL_PADDING)
        cell.setPaddingTop(CELL_PADDING)
        cell.setPaddingBottom(CELL_PADDING)

        if (source != null) {
            renderBody(docx, source.bodyElements, CellSink(cell))
        }
        return cell
    }

    /**
     * Строит модель сетки: для каждой строки — список ячеек с колонкой,
     * размахом, числом строк объединения и пометкой «занято сверху».
     */
    private fun planGrid(rows: List<XWPFTableRow>, columnCount: Int): List<List<GridSlot>> {
        val activeMerge = HashSet<Int>()
        val covered = HashSet<Pair<Int, Int>>()
        val plan = ArrayList<List<GridSlot>>(rows.size)

        rows.forEachIndexed { rowIndex, row ->
            val slots = ArrayList<GridSlot>()
            var column = 0
            for (source in row.tableCells) {
                val span = gridColumnSpan(source)
                val merge = vMergeState(source)
                val skip = merge == "continue" && activeMerge.contains(column)
                when (merge) {
                    "restart" -> activeMerge.add(column)
                    "continue" -> Unit
                    else -> activeMerge.remove(column)
                }
                if (skip) covered.add(rowIndex to column)
                slots.add(GridSlot(source, column, span, 1, skip))
                column += span
            }
            while (column < columnCount) {
                if (!covered.contains(rowIndex to column)) {
                    slots.add(GridSlot(null, column, 1, 1, false))
                }
                column++
            }
            plan.add(slots)
        }

        plan.forEachIndexed { rowIndex, slots ->
            for (slot in slots) {
                if (slot.skip || vMergeState(slot.cell) != "restart") continue
                var span = 1
                var probe = rowIndex + 1
                while (probe < rows.size && covered.contains(probe to slot.col)) {
                    span++
                    probe++
                }
                slot.rowSpan = span
            }
        }
        return plan
    }

    private fun gridColumnSpan(cell: XWPFTableCell): Int {
        val span = cell.ctTc?.tcPr?.gridSpan?.`val`?.toInt() ?: 1
        return span.coerceAtLeast(1)
    }

    private fun vMergeState(cell: XWPFTableCell?): String? {
        val merge = cell?.ctTc?.tcPr?.vMerge ?: return null
        return token(merge.`val`) ?: "continue"
    }

    // ------------------------------------------------------------------ numbering

    private fun listMarker(docx: XWPFDocument, p: XWPFParagraph): String? {
        val numId = p.numID ?: return null
        val level = (p.numIlvl ?: BigInteger.ZERO).toInt().coerceIn(0, 8)
        val numbering = docx.numbering ?: return null
        if (!numbering.numExist(numId)) return null
        val abstractId = numbering.getAbstractNumID(numId) ?: return null
        val abstractNum = numbering.getAbstractNum(abstractId) ?: return null
        val info = abstractNum.abstractNum.lvlList.getOrNull(level) ?: return null

        val format = token(info.numFmt?.`val`) ?: "decimal"
        val key = "$numId|$level"
        val value = (listCounters[key] ?: 0) + 1
        listCounters[key] = value
        for (deeper in (level + 1)..MAX_LIST_LEVEL) {
            listCounters.remove("$numId|$deeper")
        }

        return when (format) {
            "bullet" -> BULLETS[(value - 1) % BULLETS.size]
            "lowerletter" -> "${letter(value, lower = true)}."
            "upperletter" -> "${letter(value, lower = false)}."
            "lowerroman" -> "${roman(value, lower = true)}."
            "upperroman" -> "${roman(value, lower = false)}."
            else -> "$value."
        }
    }

    private fun runContainsPageBreak(p: XWPFParagraph): Boolean {
        for (run in p.runs) {
            for (br in run.ctr.brArray) {
                if (token(br.type) == "page") return true
            }
        }
        return false
    }

    // ------------------------------------------------------------------ fonts

    private fun findStyle(docx: XWPFDocument, styleId: String): XWPFStyle? {
        val styles: XWPFStyles = docx.styles ?: return null
        if (!styles.styleExist(styleId)) return null
        return styles.getStyle(styleId)
    }

    private fun fontFor(family: String?, bold: Boolean, italic: Boolean): FontChoice {
        val key = "${family?.trim()?.lowercase().orEmpty()}|$bold|$italic"
        fontCache[key]?.let { return it }
        val choice = buildFont(family, bold, italic)
        fontCache[key] = choice
        return choice
    }

    private fun buildFont(family: String?, bold: Boolean, italic: Boolean): FontChoice {
        val fonts = systemFonts()
        if (fonts.isEmpty()) return FontChoice(null, bold, italic)

        val requested = normalizeFamily(family)
        val hint = family?.lowercase().orEmpty()
        val wantMono = FONT_HINTS_MONO.any { hint.contains(it) }
        val wantSerif = FONT_HINTS_SERIF.any { hint.contains(it) }

        var pool = fonts.filter { normalizeFamily(it.family) == requested }
        if (pool.isEmpty()) {
            pool = when {
                wantMono -> fonts.filter { normalizeFamily(it.family).contains("mono") }
                wantSerif -> fonts.filter { normalizeFamily(it.family).contains("serif") }
                else -> fonts.filter {
                    val name = normalizeFamily(it.family)
                    name == "roboto" || name == "notosans" || name.startsWith("droid")
                }
            }
        }
        if (pool.isEmpty()) pool = fonts

        val regular = pool.firstOrNull { it.style in REGULAR_STYLES } ?: pool.first()
        val boldFile = pool.firstOrNull { it.style in BOLD_STYLES }
        val italicFile = pool.firstOrNull { it.style in ITALIC_STYLES }
        val boldItalicFile = pool.firstOrNull { it.style in BOLD_ITALIC_STYLES }

        var simulateBold = false
        var simulateItalic = false
        val chosen: FontFile = when {
            !bold && !italic -> regular
            bold && italic -> when {
                boldItalicFile != null -> boldItalicFile
                boldFile != null -> {
                    simulateItalic = true
                    boldFile
                }
                italicFile != null -> {
                    simulateBold = true
                    italicFile
                }
                else -> {
                    simulateBold = true
                    simulateItalic = true
                    regular
                }
            }
            bold -> boldFile ?: run {
                simulateBold = true
                regular
            }
            else -> italicFile ?: run {
                simulateItalic = true
                regular
            }
        }

        return FontChoice(pdfFont(chosen), simulateBold, simulateItalic)
    }

    private fun pdfFont(file: FontFile): PdfFont? {
        pdfFontCache[file.file.absolutePath]?.let { return it }
        val font = runCatching {
            val program = FontProgramFactory.createFont(file.file.readBytes())
            PdfFontFactory.createFont(program, PdfEncodings.IDENTITY_H)
        }.getOrNull()
        pdfFontCache[file.file.absolutePath] = font
        return font
    }

    private fun systemFonts(): List<FontFile> {
        fontFiles?.let { return it }
        val directory = fontDirectory
        val parsed = directory.listFiles { entry ->
            entry.isFile && (entry.extension.equals("ttf", true) || entry.extension.equals("otf", true))
        }?.mapNotNull { file ->
            val parts = file.nameWithoutExtension.split('-', '_')
            val last = parts.lastOrNull()?.lowercase().orEmpty()
            if (parts.size > 1 && last in STYLE_WORDS) {
                FontFile(file, parts.dropLast(1).joinToString(" "), last)
            } else {
                FontFile(file, file.nameWithoutExtension, "regular")
            }
        }?.sortedBy { it.file.name }.orEmpty()
        fontFiles = parsed
        return parsed
    }

    // ------------------------------------------------------------------ helpers

    private class FontFile(val file: File, val family: String, val style: String)

    private class FontChoice(val font: PdfFont?, val simulateBold: Boolean, val simulateItalic: Boolean)

    private class RunStyle {
        var family: String? = null
        var sizePt: Float = DEFAULT_SIZE
        var color: Color? = null
        var bold: Boolean = false
        var italic: Boolean = false
        var underline: Boolean = false
        var strike: Boolean = false
        var highlight: Color? = null
        var baseline: String? = null
        var caps: Boolean = false
        var font: PdfFont? = null
    }

    private fun borderOf(border: CTBorder?): Border? {
        if (border == null) return null
        val style = token(border.`val`) ?: return null
        if (style == "nil" || style == "none") return Border.NO_BORDER
        val sizeEighths = num(border.sz).takeIf { it > 0 } ?: 4
        val thickness = (sizeEighths / 8f).coerceAtLeast(0.5f)
        val color = rgb(hexColor(border.color)) ?: ColorConstants.BLACK
        return SolidBorder(color, thickness)
    }

    private fun onOff(value: CTOnOff?): Boolean? {
        if (value == null) return null
        val raw = value.`val` ?: return true
        return when (raw.toString().trim().lowercase()) {
            "1", "true", "on" -> true
            "0", "false", "off" -> false
            else -> null
        }
    }

    private fun token(value: Any?): String? {
        if (value == null) return null
        val text = value.toString().trim().lowercase()
        if (text.isEmpty()) return null
        return text.replace("_", "")
    }

    private fun num(value: Any?): Int = when (value) {
        null -> 0
        is Number -> value.toInt()
        else -> {
            val text = value.toString().trim()
            text.toIntOrNull() ?: text.toDoubleOrNull()?.toInt() ?: 0
        }
    }

    private fun twips(value: Int): Float = value / TWIPS_PER_POINT

    private fun hexColor(value: Any?): String? {
        var text = value?.toString()?.trim() ?: return null
        if (text.startsWith("#")) text = text.substring(1)
        if (text.equals("auto", ignoreCase = true)) return null
        if (text.length != 6) return null
        if (!text.all { it in "0123456789abcdefABCDEF" }) return null
        return text.uppercase()
    }

    private fun rgb(hex: String?): Color? {
        if (hex == null) return null
        return try {
            DeviceRgb(
                hex.substring(0, 2).toInt(16),
                hex.substring(2, 4).toInt(16),
                hex.substring(4, 6).toInt(16)
            )
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun highlightColor(name: String?): Color? {
        if (name == null) return null
        return rgb(HIGHLIGHT_COLORS[name])
    }

    private fun normalizeFamily(family: String?): String =
        family.orEmpty().lowercase().replace(Regex("[\\s\\-_]"), "")

    private fun letter(value: Int, lower: Boolean): String {
        var number = value
        val builder = StringBuilder()
        while (number > 0) {
            number--
            val code = if (lower) 'a' + number % 26 else 'A' + number % 26
            builder.insert(0, code)
            number /= 26
        }
        return builder.toString()
    }

    private fun roman(value: Int, lower: Boolean): String {
        val table = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val symbols = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var number = value.coerceAtMost(3999)
        val builder = StringBuilder()
        for (index in table.indices) {
            while (number >= table[index]) {
                builder.append(symbols[index])
                number -= table[index]
            }
        }
        return if (lower) builder.toString().lowercase() else builder.toString()
    }

    private companion object {
        const val DEFAULT_SIZE = 11f
        const val DEFAULT_COMPRESSION = 6
        const val AUTO_LEADING = 1.17f
                const val TWIPS_PER_POINT = 20f
        const val CELL_PADDING = 3f
        const val DEFAULT_TAB_STEP = 36f
        const val MAX_TAB_POSITION = 900f
        const val SUPERSCRIPT_RISE = 0.35f
        const val SUBSCRIPT_RISE = 0.25f
        const val MAX_STYLE_DEPTH = 16
        const val MAX_LIST_LEVEL = 8
        const val BASELINE_SUPER = "super"
        const val BASELINE_SUB = "sub"

        val BULLETS = arrayOf("•", "◦", "▪")

        val REGULAR_STYLES = setOf("regular", "normal", "roman", "")
        val BOLD_STYLES = setOf("bold", "semibold", "black", "heavy", "extrabold")
        val ITALIC_STYLES = setOf("italic", "oblique")
        val BOLD_ITALIC_STYLES = setOf("bolditalic", "boldoblique")

        val STYLE_WORDS = REGULAR_STYLES + BOLD_STYLES + ITALIC_STYLES + BOLD_ITALIC_STYLES +
            setOf("light", "thin", "medium", "condensed", "condensedlight", "extralight", "ultralight")

        val FONT_HINTS_SERIF = arrayOf("times", "georgia", "cambria", "garamond", "bookman", "serif", "roman")
        val FONT_HINTS_MONO = arrayOf("courier", "consol", "mono", "code")

        val HIGHLIGHT_COLORS = mapOf(
            "yellow" to "FFFF00",
            "green" to "00FF00",
            "cyan" to "00FFFF",
            "magenta" to "FF00FF",
            "blue" to "0000FF",
            "red" to "FF0000",
            "white" to "FFFFFF",
            "darkblue" to "00008B",
            "darkcyan" to "008B8B",
            "darkgreen" to "006400",
            "darkmagenta" to "8B008B",
            "darkred" to "8B0000",
            "darkyellow" to "8B8B00",
            "darkgray" to "A9A9A9",
            "lightgray" to "D3D3D3",
            "black" to "000000"
        )
    }
}
