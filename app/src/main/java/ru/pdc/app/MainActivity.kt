package ru.pdc.app

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import ru.pdc.app.convert.PortfolioProcessor
import ru.pdc.app.data.AppSettings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var cardLast: MaterialCardView
    private lateinit var tvLastName: TextView
    private lateinit var tvLastInfo: TextView
    private lateinit var btnClearHistory: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        settings = AppSettings(this)
        cardLast = findViewById(R.id.cardLast)
        tvLastName = findViewById(R.id.tvLastName)
        tvLastInfo = findViewById(R.id.tvLastInfo)
        btnClearHistory = findViewById(R.id.btnClearHistory)

        findViewById<MaterialButton>(R.id.btnCreate).setOnClickListener {
            startActivity(Intent(this, FormActivity::class.java))
        }

        findViewById<android.widget.ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        cardLast.setOnClickListener {
            val path = settings.lastPortfolioPath ?: return@setOnClickListener
            val directory = File(path)
            if (!directory.exists()) return@setOnClickListener
            startActivity(
                Intent(this, ResultActivity::class.java)
                    .putExtra(ResultActivity.EXTRA_PATH, path)
            )
        }

        btnClearHistory.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.main_clear_history_confirm)
                .setPositiveButton(R.string.action_delete) { _, _ ->
                    settings.clearLastPortfolioHistory()
                    renderLastPortfolio()
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        renderLastPortfolio()
    }

    private fun renderLastPortfolio() {
        val path = settings.lastPortfolioPath
        val directory = path?.let { File(it) }
        if (path == null || directory == null || !directory.exists() || settings.lastPortfolioCount == 0) {
            tvLastName.setText(R.string.main_last_empty)
            tvLastInfo.setText(R.string.main_last_empty_hint)
            cardLast.alpha = 0.65f
            cardLast.isClickable = false
            btnClearHistory.visibility = android.view.View.GONE
            return
        }

        cardLast.alpha = 1f
        cardLast.isClickable = true
        btnClearHistory.visibility = android.view.View.VISIBLE

        val label = listOf(settings.lastPortfolioGroup, settings.lastPortfolioFio)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        tvLastName.text = label.ifBlank { directory.name }

        val date = settings.lastPortfolioDate
            .takeIf { it > 0 }
            ?.let { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(it)) }
            .orEmpty()

        val parts = listOf(
            "${settings.lastPortfolioCount} файл(ов)",
            PortfolioProcessor.formatSize(settings.lastPortfolioSize),
            date
        ).filter { it.isNotBlank() }
        tvLastInfo.text = parts.joinToString(" · ")
    }
}
