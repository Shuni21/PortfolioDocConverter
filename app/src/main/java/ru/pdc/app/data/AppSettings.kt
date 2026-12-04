package ru.pdc.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

/**
 * Настройки приложения: сжатие PDF, шаблон имени файла, тема
 * и метаданные последнего портфолио.
 */
class AppSettings(context: Context) {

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

    fun clearLastPortfolioHistory() {
        prefs.edit()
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
    }
}
