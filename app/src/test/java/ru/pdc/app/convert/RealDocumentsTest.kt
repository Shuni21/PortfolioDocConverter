package ru.pdc.app.convert

import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Конвертация реальных студенческих работ вида
 * `ПЕ-31б_Семенюта КА_ФТС_ПЗ5.docx`.
 */
class RealDocumentsTest {

    private val docxSamples = listOf(
        "ПЕ-31б_Семенюта КА_ФТС_ПЗ5.docx",
        "ПЕ-31б_Семенюта КА_СЭВМиТ_ПЗ3.docx",
        "ПЕ-31б_Семенюта КА_ПП.docx",
        "ПЕ-31б_Сайкин ДД_ООП_КП.docx"
    )

    private fun systemFontDirectory(): File? =
        listOf(File("C:/Windows/Fonts"), File("/usr/share/fonts"), File("/Library/Fonts"))
            .firstOrNull { it.isDirectory }

    @Test
    fun parsesRealFileNames() {
        val template = "Группа_ФИО_Дисциплина_Тип"

        val pz = FileNameParser.parse("ПЕ-31б_Семенюта КА_ФТС_ПЗ5.docx", template)
        assertEquals("ПЕ-31б", pz.group)
        assertEquals("Семенюта КА", pz.fio)
        assertEquals("ФТС", pz.discipline)
        assertEquals("ПЗ5", pz.type)

        // Тип на месте дисциплины: «УП»/«ПП» распознаётся как тип
        val up = FileNameParser.parse("ПЕ-31б_Семенюта КА_УП.pdf", template)
        assertEquals("ПЕ-31б", up.group)
        assertEquals("Семенюта КА", up.fio)
        assertEquals(null, up.discipline)
        assertEquals("УП", up.type)

        val pp = FileNameParser.parse("ПЕ-31б_Семенюта КА_ПП.docx", template)
        assertEquals("ПП", pp.type)

        // Уточнение после кода
        val diary = FileNameParser.parse("ПЕ-31б_Семенюта КА_УП_Дневник.pdf", template)
        assertEquals("УП", diary.discipline)
        assertEquals("Дневник", diary.type)

        val kp = FileNameParser.parse("ПЕ-31б_Сайкин ДД_ООП_КП.docx", template)
        assertEquals("ООП", kp.discipline)
        assertEquals("КП", kp.type)
    }

    @Test
    fun convertsRealDocuments() {
        val fonts = systemFontDirectory() ?: return
        val output = Files.createTempDirectory("real-docx").toFile()
        try {
            // Один конвертер на все файлы — как в приложении: проверяет,
            // что кэш шрифтов не «протекает» между PdfDocument.
            val converter = DocxConverter(fonts)
            docxSamples.forEach { name ->
                val source = javaClass.classLoader.getResource("samples/$name")
                assertTrue("Нет образца $name", source != null)

                val target = File(output, name.replace(Regex("\\.[A-Za-z]{2,8}$"), "") + ".pdf")
                converter.convert(File(source!!.toURI()), target, compressionLevel = 6)

                assertTrue("$name: PDF не создан", target.length() > 1024)
                PdfDocument(PdfReader(target)).use { pdf ->
                    assertTrue("$name: нет страниц", pdf.numberOfPages >= 1)
                }
                println("$name -> ${target.length()} байт")
            }
        } finally {
            output.deleteRecursively()
        }
    }
}
