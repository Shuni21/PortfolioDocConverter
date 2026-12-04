package ru.pdc.app.convert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNameParserTest {

    private val template = "Группа_ФИО_Дисциплина_Тип"

    @Test
    fun parsesFullTemplate() {
        val parsed = FileNameParser.parse("ИС-21_Иванов И.И._Базы данных_Лабораторная.docx", template)
        assertEquals("ИС-21", parsed.group)
        assertEquals("Иванов И.И.", parsed.fio)
        assertEquals("Базы данных", parsed.discipline)
        assertEquals("Лабораторная", parsed.type)
    }

    @Test
    fun parsesWithoutExtensionAndExtraParts() {
        val parsed = FileNameParser.parse("ИС-21_Иванов И.И._Базы данных_Лабораторная_2", template)
        assertEquals("ИС-21", parsed.group)
        assertEquals("Базы данных", parsed.discipline)
        assertEquals("Лабораторная_2", parsed.type)
    }

    @Test
    fun ignoresMissingParts() {
        val parsed = FileNameParser.parse("Базы данных_Контрольная.docx", template)
        assertNull(parsed.group)
        assertNull(parsed.fio)
        assertEquals("Базы данных", parsed.discipline)
        assertEquals("Контрольная", parsed.type)
    }

    @Test
    fun supportsCustomTemplateOrder() {
        val parsed = FileNameParser.parse("Иванов И.И._ИС-21_Математика.docx", "ФИО_Группа_Дисциплина")
        assertEquals("Иванов И.И.", parsed.fio)
        assertEquals("ИС-21", parsed.group)
        assertEquals("Математика", parsed.discipline)
        assertNull(parsed.type)
    }

    @Test
    fun keepsPositionWhenPartIsEmpty() {
        val parsed = FileNameParser.parse("ПЕ-31б_ _ФТС_ПЗ4.docx", template)
        assertEquals("ПЕ-31б", parsed.group)
        assertNull(parsed.fio)
        assertEquals("ФТС", parsed.discipline)
        assertEquals("ПЗ4", parsed.type)
    }

    @Test
    fun handlesEmptyNames() {
        val parsed = FileNameParser.parse("docx", template)
        assertNull(parsed.group)
        assertNull(parsed.discipline)
    }
}
