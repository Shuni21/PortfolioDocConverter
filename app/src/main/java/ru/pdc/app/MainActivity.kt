package ru.pdc.app

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
    private lateinit var olderHistory: LinearLayout
    private var currentHistory: List<AppSettings.PortfolioHistoryEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        settings = AppSettings(this)
        cardLast = findViewById(R.id.cardLast)
        tvLastName = findViewById(R.id.tvLastName)
        tvLastInfo = findViewById(R.id.tvLastInfo)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        olderHistory = findViewById(R.id.olderHistory)

        findViewById<MaterialButton>(R.id.btnCreate).setOnClickListener {
            startActivity(Intent(this, FormActivity::class.java))
        }

        findViewById<android.widget.ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        cardLast.setOnClickListener {
            currentHistory.firstOrNull()?.let { openPortfolio(it.path) }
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
        currentHistory = settings.portfolioHistory.filter { File(it.path).isDirectory }
        olderHistory.removeAllViews()
        if (currentHistory.isEmpty()) {
            tvLastName.setText(R.string.main_last_empty)
            tvLastInfo.setText(R.string.main_last_empty_hint)
            cardLast.alpha = 0.65f
            cardLast.isClickable = false
            btnClearHistory.visibility = View.GONE
            return
        }

        val latest = currentHistory.first()
        cardLast.alpha = 1f
        cardLast.isClickable = true
        btnClearHistory.visibility = View.VISIBLE

        val label = listOf(latest.group, latest.fio)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        tvLastName.text = label.ifBlank { File(latest.path).name }
        tvLastInfo.text = portfolioInfo(latest)

        currentHistory.drop(1).forEach { entry ->
            val card = LayoutInflater.from(this)
                .inflate(R.layout.item_history_portfolio, olderHistory, false)
            val historyName = card.findViewById<TextView>(R.id.tvHistoryName)
            val historyInfo = card.findViewById<TextView>(R.id.tvHistoryInfo)
            val historyLabel = listOf(entry.group, entry.fio)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            historyName.text = historyLabel.ifBlank { File(entry.path).name }
            historyInfo.text = portfolioInfo(entry)
            card.setOnClickListener { openPortfolio(entry.path) }
            olderHistory.addView(card)
        }
    }

    private fun portfolioInfo(entry: AppSettings.PortfolioHistoryEntry): String {
        val date = entry.date
            .takeIf { it > 0 }
            ?.let { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(it)) }
            .orEmpty()
        return listOf(
            "${entry.count} файл(ов)",
            PortfolioProcessor.formatSize(entry.size),
            date
        ).filter { it.isNotBlank() }
            .joinToString(" · ")
    }

    private fun openPortfolio(path: String) {
        if (!File(path).isDirectory) return
        startActivity(
            Intent(this, ResultActivity::class.java)
                .putExtra(ResultActivity.EXTRA_PATH, path)
        )
    }
}
