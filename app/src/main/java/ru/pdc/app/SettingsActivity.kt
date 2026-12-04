package ru.pdc.app

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import ru.pdc.app.data.AppSettings

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var tvCompressionValue: TextView
    private lateinit var seekCompression: SeekBar
    private lateinit var tvTemplateValue: TextView
    private lateinit var tvTemplateError: TextView
    private lateinit var tvThemeValue: TextView
    private lateinit var tvSaved: TextView

    private var saveRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        settings = AppSettings(this)
        tvCompressionValue = findViewById(R.id.tvCompressionValue)
        seekCompression = findViewById(R.id.seekCompression)
        tvTemplateValue = findViewById(R.id.tvTemplateValue)
        tvTemplateError = findViewById(R.id.tvTemplateError)
        tvThemeValue = findViewById(R.id.tvThemeValue)
        tvSaved = findViewById(R.id.tvSaved)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        // Сжатие PDF
        seekCompression.progress = settings.compressionLevel
        tvCompressionValue.text = settings.compressionLevel.toString()
        seekCompression.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                tvCompressionValue.text = value.toString()
                if (fromUser) scheduleSave()
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })

        // Правила разбора имён — тап по карточке открывает редактирование
        tvTemplateValue.text = settings.nameTemplate
        findViewById<android.view.View>(R.id.cardTemplate).setOnClickListener { editTemplate() }

        // Оформление — тап по карточке открывает выбор темы
        tvThemeValue.text = themeLabel(settings.themeMode)
        findViewById<android.view.View>(R.id.cardTheme).setOnClickListener { chooseTheme() }
    }

    private fun editTemplate() {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(tvTemplateValue.text)
            setSelection(text.length)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_template)
            .setView(field)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                val template = field.text.toString().trim()
                val parts = template.split("_").filter { it.isNotBlank() }
                if (parts.size < 2) {
                    tvTemplateError.setText(R.string.settings_template_error)
                    tvTemplateError.visibility = android.view.View.VISIBLE
                    return@setPositiveButton
                }
                tvTemplateError.visibility = android.view.View.GONE
                tvTemplateValue.text = template
                settings.nameTemplate = template
                flashSaved()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun chooseTheme() {
        val labels = arrayOf(
            getString(R.string.settings_theme_dark),
            getString(R.string.settings_theme_light),
            getString(R.string.settings_theme_system)
        )
        val modes = arrayOf(
            AppSettings.THEME_DARK,
            AppSettings.THEME_LIGHT,
            AppSettings.THEME_SYSTEM
        )
        val current = modes.indexOf(settings.themeMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_theme)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                val mode = modes[which]
                settings.themeMode = mode
                tvThemeValue.text = themeLabel(mode)
                flashSaved()
                AppCompatDelegate.setDefaultNightMode(
                    when (mode) {
                        AppSettings.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                        AppSettings.THEME_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                        else -> AppCompatDelegate.MODE_NIGHT_YES
                    }
                )
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun themeLabel(mode: String): String = when (mode) {
        AppSettings.THEME_LIGHT -> getString(R.string.settings_theme_light)
        AppSettings.THEME_SYSTEM -> getString(R.string.settings_theme_system)
        else -> getString(R.string.settings_theme_dark)
    }

    private fun scheduleSave() {
        saveRunnable?.let { tvSaved.removeCallbacks(it) }
        val runnable = Runnable { persist() }
        saveRunnable = runnable
        tvSaved.postDelayed(runnable, 500)
    }

    private fun persist() {
        settings.compressionLevel = seekCompression.progress
        flashSaved()
    }

    private fun flashSaved() {
        tvSaved.visibility = android.view.View.VISIBLE
        tvSaved.postDelayed({ tvSaved.visibility = android.view.View.GONE }, 1500)
    }

    override fun onDestroy() {
        saveRunnable?.let { tvSaved.removeCallbacks(it) }
        persist()
        super.onDestroy()
    }
}
