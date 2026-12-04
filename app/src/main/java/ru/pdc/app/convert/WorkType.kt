package ru.pdc.app.convert

import java.util.Locale

/**
 * Словарь типов учебных работ по шаблону имени файла `Группа_ФИО_Дисциплина_Тип`.
 *
 * Тип в имени может быть с номером («ПЗ5») или с уточнением («УП_Дневник») —
 * в обоих случаях распознаётся код («ПЗ», «УП»), по которому подбирается
 * название папки в портфолио.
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

    /** Типы, при которых файл нужно переделать (переименовать). */
    private val REJECTED = setOf("ПР")

    /** Папка для файлов, в имени которых нет типа работы. */
    const val NO_TYPE_FOLDER = "Награждения"

    /** «ПЗ5» → «ПЗ», «УП_Дневник» → «УП», «Реферат» → «РЕФЕРАТ». */
    fun code(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        val letters = Regex("^[A-Za-zА-Яа-яЁё]+").find(text)?.value ?: return null
        return letters.uppercase(Locale.ROOT)
    }

    /** Название папки по типу работы; null — тип не найден в словаре. */
    fun folder(value: String?): String? = code(value)?.let { FOLDERS[it] }

    /** Тип есть в словаре (ПЗ, ЛР, УП, ПП, КР, КП). */
    fun isKnown(value: String?): Boolean = folder(value) != null

    /** Файл с этим типом нужно переделать (например, «ПР» вместо «ПЗ»). */
    fun isRejected(value: String?): Boolean = code(value)?.let { it in REJECTED } == true
}
