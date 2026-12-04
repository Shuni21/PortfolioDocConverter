package ru.pdc.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Настройки приложения: сжатие PDF, шаблон имени файла, тема
 * и история созданных портфолио.
 */
class AppSettings(context: Context) {

    data class PortfolioHistoryEntry(
        val path: String,
        val date: Long,
        val count: Int,
        val size: Long,
        val group: String,
        val fio: String
    )

    private val prefs: SharedPreferences =
        context.getSharedPreferences("portfolio_settings", Context.MODE_PRIVATE)

    var compressionLevel: Int
        get() = prefs.getInt(KEY_COMPRESSION, DEFAULT_COMPRESSION).coerceIn(0, 9)
        set(value) = prefs.edit().putInt(KEY_COMPRESSION, value.coerceIn(0, 9)).apply()

    var nameTemplate: String
        get() = prefs.getString(KEY_TEMPLATE, DEFAULT_TEMPLATE) ?: DEFAULT_TEMPLATE
        set(value) = prefs.edit().putString(KEY_TEMPLATE, value.trim()).apply()

    /** "dark" | "light" | "system" */
    var themeMode: String
        get() = prefs.getString(KEY_THEME, THEME_DARK) ?: THEME_DARK
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    var lastPortfolioPath: String?
        get() = prefs.getString(KEY_LAST_PATH, null)
        set(value) = prefs.edit().putString(KEY_LAST_PATH, value).apply()

    var lastPortfolioDate: Long
        get() = prefs.getLong(KEY_LAST_DATE, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_DATE, value).apply()

    var lastPortfolioCount: Int
        get() = prefs.getInt(KEY_LAST_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_COUNT, value).apply()

    var lastPortfolioSize: Long
        get() = prefs.getLong(KEY_LAST_SIZE, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SIZE, value).apply()

    var lastPortfolioGroup: String
        get() = prefs.getString(KEY_LAST_GROUP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_GROUP, value).apply()

    var lastPortfolioFio: String
        get() = prefs.getString(KEY_LAST_FIO, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_FIO, value).apply()

    val portfolioHistory: List<PortfolioHistoryEntry>
        get() {
            val stored = prefs.getString(KEY_HISTORY, null)
            if (stored == null) {
                val legacyPath = lastPortfolioPath
                return if (!legacyPath.isNullOrBlank() && lastPortfolioCount > 0) {
                    listOf(
                        PortfolioHistoryEntry(
                            legacyPath,
                            lastPortfolioDate,
                            lastPortfolioCount,
                            lastPortfolioSize,
                            lastPortfolioGroup,
                            lastPortfolioFio
                        )
                    )
                } else {
                    emptyList()
                }
            }

            return try {
                val array = JSONArray(stored)
                (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    PortfolioHistoryEntry(
                        path = item.getString("path"),
                        date = item.getLong("date"),
                        count = item.getInt("count"),
                        size = item.getLong("size"),
                        group = item.getString("group"),
                        fio = item.getString("fio")
                    )
                }.sortedByDescending { it.date }
            } catch (error: JSONException) {
                throw IllegalStateException("Не удалось прочитать историю портфолио", error)
            }
        }

    fun addPortfolioToHistory(entry: PortfolioHistoryEntry) {
        val updated = (listOf(entry) + portfolioHistory.filterNot { it.path == entry.path })
            .sortedByDescending { it.date }
        val array = JSONArray()
        updated.forEach { item ->
            array.put(
                JSONObject()
                    .put("path", item.path)
                    .put("date", item.date)
                    .put("count", item.count)
                    .put("size", item.size)
                    .put("group", item.group)
                    .put("fio", item.fio)
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    fun clearLastPortfolioHistory() {
        prefs.edit()
            .remove(KEY_HISTORY)
            .remove(KEY_LAST_PATH)
            .remove(KEY_LAST_DATE)
            .remove(KEY_LAST_COUNT)
            .remove(KEY_LAST_SIZE)
            .remove(KEY_LAST_GROUP)
            .remove(KEY_LAST_FIO)
            .apply()
    }

    /** Применяет выбранную тему к приложению. */
    fun applyTheme() {
        val mode = when (themeMode) {
            THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            THEME_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    companion object {
        const val DEFAULT_COMPRESSION = 6
        const val DEFAULT_TEMPLATE = "Группа_ФИО_Дисциплина_Тип"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val THEME_SYSTEM = "system"

        private const val KEY_COMPRESSION = "compression"
        private const val KEY_TEMPLATE = "template"
        private const val KEY_THEME = "theme"
        private const val KEY_LAST_PATH = "last_path"
        private const val KEY_LAST_DATE = "last_date"
        private const val KEY_LAST_COUNT = "last_count"
        private const val KEY_LAST_SIZE = "last_size"
        private const val KEY_LAST_GROUP = "last_group"
        private const val KEY_LAST_FIO = "last_fio"
        private const val KEY_HISTORY = "portfolio_history"
    }
}
