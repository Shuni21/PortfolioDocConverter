package ru.pdc.app.convert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
/**
 * Правила раскладки: тип работы → папка, «Награждения» на уровне ФИО,
 * отказ для «ПР».
 */
class PortfolioLayoutTest {

    private val template = "Группа_ФИО_Дисциплина_Тип"
    private val group = "ПЕ-31б"
    private val fio = "Семенюта КА"

    private fun layout(fileName: String): PortfolioLayout.Layout? =
        PortfolioLayout.resolve(FileNameParser.parse(fileName, template), group, fio)

    // --- папки по типу работы ------------------------------------------

    @Test
    fun practicalTasksGoToFolder() {
        val result = layout("ПЕ-31б_Семенюта КА_ФТС_ПЗ5.docx")!!
        assertEquals("ФТС", result.discipline)
        assertEquals("Практические занятия", result.typeFolder)
        assertEquals(
            listOf("ПЕ-31б", "Семенюта КА", "ФТС", "Практические занятия"),
            result.path
        )
    }

    @Test
    fun labWorksGoToFolder() {
        val result = layout("ПЕ-31б_Семенюта КА_СЭВМиТ_ЛР2.docx")!!
        assertEquals("Лабораторные работы", result.typeFolder)
    }

    @Test
    fun courseWorkAndProjectHaveFolders() {
        assertEquals("Курсовая работа", layout("ПЕ-31б_Сайкин ДД_ООП_КР.docx")!!.typeFolder)
        assertEquals("Курсовой проект", layout("ПЕ-31б_Сайкин ДД_ООП_КП.docx")!!.typeFolder)
    }

    @Test
    fun detailAfterCodeKeepsFolder() {
        // «после УП/ПП есть "Дневник"» — папка берётся по коду перед ним
        val up = layout("ПЕ-31б_Семенюта КА_УП_Дневник.pdf")!!
        assertEquals("Учебная практика", up.discipline)
        assertNull(up.typeFolder) // не дублируем: файл лежит в папке УП
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Учебная практика"), up.path)

        val pp = layout("ПЕ-31б_Семенюта КА_ФТС_ПП_Дневник.docx")!!
        assertEquals("ФТС", pp.discipline)
        assertEquals("Производственная практика", pp.typeFolder)
    }

    @Test
    fun reportInsidePracticeGoesToItsFolder() {
        val result = layout("ПЕ-31б_Семенюта КА_УП_Отчет.docx")!!
        assertEquals("Учебная практика", result.discipline)
        assertNull(result.typeFolder)
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Учебная практика"), result.path)
    }

    @Test
    fun practiceWithoutDisciplineUsesTypeAsDiscipline() {
        val up = layout("ПЕ-31б_Семенюта КА_УП.pdf")!!
        assertEquals("Учебная практика", up.discipline)
        assertNull(up.typeFolder)
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Учебная практика"), up.path)

        val pp = layout("ПЕ-31б_Семенюта КА_ПП.docx")!!
        assertEquals("Производственная практика", pp.discipline)
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Производственная практика"), pp.path)
    }

    // --- «Награждения»: отдельная папка под ФИО, не внутри дисциплин ---

    @Test
    fun missingTypeCreatesAwardFolderOutsideDisciplines() {
        val noType = layout("ПЕ-31б_Семенюта КА_ФТС.docx")!!
        assertEquals("Награждения", noType.typeFolder)
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Награждения"), noType.path)
    }

    @Test
    fun unknownTypeGoesToAwardsNotInsideDiscipline() {
        // «Грамота»/«Сертификат»/«НПК» — не типы работы: минуя дисциплину
        val certificate = layout("ПЕ-31б_Семенюта КА_ФТС_Сертификат.docx")!!
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Награждения"), certificate.path)

        val npk = layout("ПЕ-31б_Семенюта КА_ФТС_НПК.docx")!!
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Награждения"), npk.path)
    }

    @Test
    fun awardWithoutAnyDisciplineAlsoGoesToAwards() {
        val result = layout("ПЕ-31б_Семенюта КА_Грамота.docx")!!
        assertEquals(listOf("ПЕ-31б", "Семенюта КА", "Награждения"), result.path)
    }

    // --- тип «ПР» обрабатывается как «ПЗ» --------------------------------

    @Test
    fun prTypeTreatedAsPz() {
        val result = layout("ПЕ-31б_Семенюта КА_ФТС_ПР3.docx")!!
        assertEquals("ФТС", result.discipline)
        assertEquals("Практические занятия", result.typeFolder)
        assertEquals(
            listOf("ПЕ-31б", "Семенюта КА", "ФТС", "Практические занятия"),
            result.path
        )

        assertEquals("ПЗ", WorkType.code("ПР"))
        assertEquals("ПЗ", WorkType.code("ПР3"))
        assertEquals("ПЗ", WorkType.code("ПЗ5"))
        assertNotNull(WorkType.code("УП_Дневник"))
        assertEquals("УП", WorkType.code("УП_Дневник"))
        assertNull(WorkType.folder("Дневник"))
    }

    @Test
    fun prInFileNameRenamedToPz() {
        assertEquals(
            "ПЕ-31б_Семенюта КА_ФТС_ПЗ3.docx",
            WorkType.fixFileName("ПЕ-31б_Семенюта КА_ФТС_ПР3.docx", "ПР3")
        )
        assertEquals(
            "ПЕ-31б_Семенюта КА_ПЗ.docx",
            WorkType.fixFileName("ПЕ-31б_Семенюта КА_ПР.docx", "ПР")
        )
        // Другие типы не трогаем.
        assertEquals(
            "ПЕ-31б_Семенюта КА_ФТС_ПЗ5.docx",
            WorkType.fixFileName("ПЕ-31б_Семенюта КА_ФТС_ПЗ5.docx", "ПЗ5")
        )
    }

    // --- подстановка из формы -------------------------------------------

    @Test
    fun fallsBackToFormValues() {
        val result = layout("ФТС_ПЗ1.docx")!!
        assertEquals("ПЕ-31б", result.group)
        assertEquals("Семенюта КА", result.fio)
        assertEquals("ФТС", result.discipline)
        assertEquals("Практические занятия", result.typeFolder)
    }
}
