package ru.pdc.app.convert

import java.util.Locale

/**
 * Словарь типов учебных работ по шаблону имени файла `Группа_ФИО_Дисциплина_Тип`.
 *
 * Тип в имени может быть с номером («ПЗ5») или с уточнением («УП_Дневник») —
 * в обоих случаях распознаётся код («ПЗ», «УП»), по которому подбирается
 * название папки в портфолио.
 *
 * Тип «ПР» автоматически считается «ПЗ»: файл попадает в «Практические
 * занятия», а в имени «ПР» заменяется на «ПЗ».
 */
object WorkType {

    /** Код типа → название папки. */
    private val FOLDERS = mapOf(
        "ПЗ" to "Практические занятия",
        "ЛР" to "Лабораторные работы",
        "УП" to "Учебная практика",
        "ПП" to "Производственная практика",
        "КР" to "Курсовая работа",
        "КП" to "Курсовой проект"
    )

    /** Синонимы типов: «ПР» — то же самое, что «ПЗ». */
    private val ALIASES = mapOf("ПР" to "ПЗ")

    /** Папка для файлов, в имени которых нет типа работы. */
    const val NO_TYPE_FOLDER = "Награждения"

    /** «ПЗ5» → «ПЗ», «УП_Дневник» → «УП», «ПР3» → «ПЗ», «Реферат» → «РЕФЕРАТ». */
    fun code(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        val letters = Regex("^[A-Za-zА-Яа-яЁё]+").find(text)?.value ?: return null
        val upper = letters.uppercase(Locale.ROOT)
        return ALIASES[upper] ?: upper
    }

    /** Название папки по типу работы; null — тип не найден в словаре. */
    fun folder(value: String?): String? = code(value)?.let { FOLDERS[it] }

    /** Тип есть в словаре (ПЗ, ЛР, УП, ПП, КР, КП); «ПР» считается «ПЗ». */
    fun isKnown(value: String?): Boolean = folder(value) != null

    /**
     * Заменяет «ПР» на «ПЗ» в имени файла, сохраняя номер:
     * «..._ПР3.docx» → «..._ПЗ3.docx». Остальные типы не меняются.
     */
    fun fixFileName(fileName: String, type: String?): String {
        val text = type?.trim().orEmpty()
        if (text.isEmpty()) return fileName
        val letters = Regex("^[A-Za-zА-Яа-яЁё]+").find(text)?.value ?: return fileName
        if (!letters.equals("ПР", ignoreCase = true)) return fileName
        val index = fileName.lastIndexOf(text, ignoreCase = true)
        if (index < 0) return fileName
        val fixed = "ПЗ" + text.substring(letters.length)
        return fileName.replaceRange(index, index + text.length, fixed)
    }
}
