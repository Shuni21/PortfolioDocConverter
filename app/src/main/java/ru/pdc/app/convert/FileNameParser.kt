package ru.pdc.app.convert

/**
 * Разбор имени файла DOCX по шаблону вида `Группа_ФИО_Дисциплина_Тип`.
 *
 * Части имени разделяются знаком `_`. Каждая часть шаблона сопоставляется
 * с одноимённой частью имени файла; лишние части добавляются к последнему
 * распознанному полю, недостающие считаются неизвестными.
 */
object FileNameParser {

    data class ParsedName(
        val group: String?,
        val fio: String?,
        val discipline: String?,
        val type: String?
    )

    /** Канонические поля в порядке следования в шаблоне. */
    private val KEYS = mapOf(
        "группа" to "group",
        "group" to "group",
        "фио" to "fio",
        "фамилия" to "fio",
        "фамилияимяотчество" to "fio",
        "name" to "fio",
        "дисциплина" to "discipline",
        "предмет" to "discipline",
        "discipline" to "discipline",
        "тип" to "type",
        "вид" to "type",
        "type" to "type"
    )

    fun parse(fileName: String, template: String): ParsedName {
        // Убираем только расширение в конце («.docx»), но не точки внутри ФИО.
        val base = fileName.replace(Regex("\\.[A-Za-z]{2,8}$"), "")
        // Пустые части сохраняем — из-за них соблюдается позиция полей
        // («ПЕ-31б_ _ФТС_ПЗ4»: пустое ФИО не сдвигает дисциплину).
        val rawParts = base.split('_').map { it.trim() }
        val slots = template.split('_').map { normalize(it) }

        val typeLast = rawParts.size == slots.size - 1 &&
            KEYS[slots.lastOrNull()] == "type" &&
            WorkType.isKnown(rawParts.last())
        // «ПЕ-31б_Семенюта КА_УП» / «ПЕ-31б_Семенюта КА_ПП»: частей на одну
        // меньше слотов, а последняя часть — известный тип работы. Тогда тип
        // уходит в свой слот, а на месте дисциплины остаётся пустота.
        val parts: List<String?> =
            if (typeLast) {
                rawParts.dropLast(1) + null + listOf(rawParts.last())
            } else {
                rawParts
            }

        // Имя целиком по шаблону — сопоставляем по порядку; имя короче шаблона —
        // дописываем к концу (группа и ФИО при этом берутся из формы).
        // Исключение — «Группа_ФИО_Дисциплина» (на одну часть меньше, типа нет):
        // первая часть похожа на группу (содержит цифры), значит читаем по порядку.
        val leftAligned = rawParts.size == slots.size - 1 &&
            !typeLast &&
            KEYS[slots.firstOrNull()] == "group" &&
            Regex("\\d").containsMatchIn(rawParts.first())
        val offset = when {
            leftAligned -> 0
            parts.size in 1 until slots.size -> slots.size - parts.size
            else -> 0
        }

        val values = HashMap<String, String>()
        var lastKey: String? = null
        slots.forEachIndexed { index, slot ->
            val key = KEYS[slot] ?: return@forEachIndexed
            lastKey = key
            val value = parts.getOrNull(index - offset)
            if (!value.isNullOrBlank() && !values.containsKey(key)) {
                values[key] = value
            }
        }

        // Лишние части имени (например, «_Тип_2») дописываем к последнему полю.
        if (parts.size > slots.size && lastKey != null) {
            val tail = parts.subList(slots.size, parts.size).joinToString("_")
            val existing = values[lastKey].orEmpty()
            values[lastKey] = if (existing.isEmpty()) tail else "${existing}_$tail"
        }

        return ParsedName(
            group = values["group"],
            fio = values["fio"],
            discipline = values["discipline"],
            type = values["type"]
        )
    }

    private fun normalize(token: String): String =
        token.lowercase()
            .replace(Regex("[\\s\\-./]"), "")
            .replace("ё", "е")
}
