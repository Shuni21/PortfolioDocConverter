package ru.pdc.app.convert

/**
 * Правила раскладки файлов по папкам: группа → ФИО → дисциплина → тип работы.
 *
 * - ПЗ → «Практические занятия», ЛР → «Лабораторные работы»,
 *   УП → «Учебная практика», ПП → «Производственная практика»,
 *   КР → «Курсовая работа», КП → «Курсовой проект».
 * - Уточнение после кода не меняет папку: «УП_Дневник» и «ПП_Дневник»
 *   ложатся в папку УП/ПП соответственно.
 * - Типа нет или тип неизвестен («Грамота», «НПК», «Сертификат») —
 *   отдельная папка «Награждения» сразу под ФИО,
 *   минуя дисциплины: `Группа/ФИО/Награждения`.
 * - Тип «ПР» → файл нужно переделать ([resolve] возвращает null).
 */
object PortfolioLayout {

    data class Layout(
        val group: String,
        val fio: String,
        /** Дисциплина из имени файла; пусто — для награждений. */
        val discipline: String,
        /** Папка типа работы; null — файл лежит прямо в папке дисциплины. */
        val typeFolder: String?,
        /** Путь папок от корня портфолио. */
        val path: List<String>
    )

    /**
     * Определяет путь для файла.
     *
     * @param parsed разобранное имя файла
     * @param fallbackGroup группа из формы (когда её нет в имени файла)
     * @param fallbackFio ФИО из формы
     * @return null — файл нужно переделать
     */
    fun resolve(
        parsed: FileNameParser.ParsedName,
        fallbackGroup: String,
        fallbackFio: String
    ): Layout? {
        if (WorkType.isRejected(parsed.type)) return null

        val rawDiscipline = parsed.discipline?.takeIf { it.isNotBlank() }
        val rawType = parsed.type?.takeIf { it.isNotBlank() }
        val group = parsed.group?.takeIf { it.isNotBlank() }
            ?: fallbackGroup.ifBlank { "Без группы" }
        val fio = parsed.fio?.takeIf { it.isNotBlank() }
            ?: fallbackFio.ifBlank { "Без имени" }

        val typeKnown = WorkType.isKnown(rawType)
        val disciplineKnown = WorkType.isKnown(rawDiscipline)

        // Ни типа, ни дисциплины-типа: грамоты, сертификаты, НПК и прочее
        // лежат в отдельной папке «Награждения» — сразу под ФИО,
        // не внутри дисциплин.
        if (!typeKnown && !disciplineKnown) {
            return Layout(
                group = group,
                fio = fio,
                discipline = rawDiscipline.orEmpty(),
                typeFolder = WorkType.NO_TYPE_FOLDER,
                path = listOf(group, fio, WorkType.NO_TYPE_FOLDER)
            )
        }

        // Дисциплина: «УП» → «Учебная практика»; если дисциплины нет,
        // подставляем название типа («ПЕ-31б_Семенюта КА_УП»).
        val discipline = WorkType.folder(rawDiscipline) ?: rawDiscipline
            ?: WorkType.folder(rawType)
            ?: "Без дисциплины"

        // Папка типа: словарь по типу → по дисциплине («УП_Дневник» ложится
        // в папку УП) → текст типа как есть.
        val typeFolder = rawType
            ?.let { WorkType.folder(it) ?: WorkType.folder(rawDiscipline) ?: it }
            // Совпадение (УП → «Учебная практика») — папка не дублируется.
            ?.takeIf { it != discipline }

        return Layout(
            group = group,
            fio = fio,
            discipline = discipline,
            typeFolder = typeFolder,
            path = listOfNotNull(group, fio, discipline, typeFolder)
        )
    }

    /** Сообщение о файле, который нужно переделать. */
    fun rejectionMessage(fileName: String, type: String?): String =
        "Нужно переделать «$fileName»: тип «${type?.trim().orEmpty()}» не используется — " +
            "укажите ПЗ (Практические занятия)"
}
