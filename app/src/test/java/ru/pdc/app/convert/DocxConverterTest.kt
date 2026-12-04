package ru.pdc.app.convert

import org.apache.poi.xwpf.usermodel.BreakType
import org.apache.poi.xwpf.usermodel.ParagraphAlignment
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.xwpf.usermodel.XWPFTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge
import java.io.File
import java.nio.file.Files

/**
 * Проверка ядра конвертера: DOCX -> PDF (офлайн, Apache POI + iText).
 *
 * Тест выполняется на компьютере, поэтому шрифты берутся из системного
 * каталога ОС; на Android тот же код читает /system/fonts.
 */
class DocxConverterTest {

    private fun systemFontDirectory(): File? =
        listOf(File("C:/Windows/Fonts"), File("/usr/share/fonts"), File("/Library/Fonts"))
            .firstOrNull { it.isDirectory }

    @Test
    fun convertsDocxToPdf() {
        val fonts = systemFontDirectory() ?: return
        

        val work = Files.createTempDirectory("docx-test").toFile()
        try {
            val source = File(work, "sample.docx")
            val target = File(work, "sample.pdf")
            buildSampleDocument(source)

            DocxConverter(fonts).convert(source, target, compressionLevel = 6)

            assertTrue("PDF не создан", target.exists())
            assertTrue("PDF пустой", target.length() > 1024)

            val header = target.inputStream().use { input ->
                val bytes = ByteArray(4)
                input.read(bytes)
                String(bytes)
            }
            assertEquals("%PDF", header)

            // Открываем результат повторно — проверяем целостность структуры.
            com.itextpdf.kernel.pdf.PdfDocument(
                com.itextpdf.kernel.pdf.PdfReader(target)
            ).use { pdf ->
                assertTrue("Нет страниц", pdf.numberOfPages >= 2)
            }
        } finally {
            work.deleteRecursively()
        }
    }

    private fun buildSampleDocument(target: File) {
        XWPFDocument().use { doc ->
            val title = doc.createParagraph()
            title.alignment = ParagraphAlignment.CENTER
            val titleRun = title.createRun()
            titleRun.setText("Портфолио студента")
            titleRun.isBold = true
            titleRun.fontSize = 18
            titleRun.setColor("7C6CF0")

            val body = doc.createParagraph()
            body.alignment = ParagraphAlignment.BOTH
            val bodyRun = body.createRun()
            bodyRun.setText("Обычный абзац с кириллицей, ")
            bodyRun.isItalic = true
            val boldRun = body.createRun()
            boldRun.setText("жирный фрагмент")
            boldRun.isBold = true
            boldRun.underline = org.apache.poi.xwpf.usermodel.UnderlinePatterns.SINGLE
            val tailRun = body.createRun()
            tailRun.setText(" и цвет #FF0000.")
            tailRun.setColor("FF0000")

            // Табуляция и разрыв страницы
            val tabbed = doc.createParagraph()
            val tabRun = tabbed.createRun()
            tabRun.setText("Первая колонка")
            tabRun.addBreak()
            tabRun.setText("Строка после переноса")

            val pageBreak = doc.createParagraph()
            pageBreak.createRun().addBreak(BreakType.PAGE)

            val afterBreak = doc.createParagraph()
            afterBreak.createRun().setText("Текст после разрыва страницы")

            // Таблица 2x2 с вертикальным объединением в первом столбце
            val table: XWPFTable = doc.createTable(3, 2)
            table.getRow(0).getCell(0).setText("Объединено")
            table.getRow(0).getCell(1).setText("Шапка 2")
            table.getRow(1).getCell(0).setText("")
            table.getRow(1).getCell(1).setText("Строка 2")
            table.getRow(2).getCell(0).setText("Итог")
            table.getRow(2).getCell(1).setText("Значение")

            val merged = table.getRow(1).getCell(0)
            val tcPr = merged.ctTc.tcPr ?: merged.ctTc.addNewTcPr()
            val vMerge = tcPr.addNewVMerge()
            vMerge.`val` = STMerge.CONTINUE

            Files.newOutputStream(target.toPath()).use { out -> doc.write(out) }
        }
    }
}
