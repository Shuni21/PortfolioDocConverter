package ru.pdc.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import ru.pdc.app.convert.PortfolioProcessor
import ru.pdc.app.data.AppSettings
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ConversionActivity : AppCompatActivity() {

    private lateinit var tvPercent: TextView
    private lateinit var tvStatus: TextView
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var btnCancel: MaterialButton

    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)

    private val askNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_conversion)

        tvPercent = findViewById(R.id.tvPercent)
        tvStatus = findViewById(R.id.tvStatus)
        progressBar = findViewById(R.id.progressBar)
        btnCancel = findViewById(R.id.btnCancel)

        AppNotifications.cancelCompleted(this)
        requestNotificationPermission()

        btnCancel.setOnClickListener {
            cancelled.set(true)
            btnCancel.isEnabled = false
            tvStatus.text = "Останавливаем…"
        }

        startConversion()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun startConversion() {
        val settings = AppSettings(this)
        val group = Session.group
        val fio = Session.fio
        val inputs = Session.inputs

        if (inputs.isEmpty()) {
            finish()
            return
        }

        executor.execute {
            val processor = PortfolioProcessor(applicationContext)
            try {
                val result = processor.process(
                    group = group,
                    fio = fio,
                    template = settings.nameTemplate,
                    compressionLevel = settings.compressionLevel,
                    inputs = inputs
                ) { percent, message ->
                    if (cancelled.get()) throw java.util.concurrent.CancellationException()
                    runOnUiThread { renderProgress(percent, message) }
                }
                runOnUiThread { onFinished(result) }
            } catch (error: java.util.concurrent.CancellationException) {
                runOnUiThread { onCancelled() }
            } catch (error: Throwable) {
                runOnUiThread { onFailed(error) }
            }
        }
    }

    private fun renderProgress(percent: Int, message: String) {
        if (isDestroyed) return
        tvPercent.text = "$percent%"
        progressBar.progress = percent
        tvStatus.text = message
        AppNotifications.notify(this, AppNotifications.progress(this, percent, message))
    }

    private fun onFinished(result: PortfolioProcessor.Result) {
        if (isDestroyed) return
        AppNotifications.cancel(this)

        val settings = AppSettings(this)
        settings.addPortfolioToHistory(
            AppSettings.PortfolioHistoryEntry(
                path = result.root.absolutePath,
                date = System.currentTimeMillis(),
                count = result.succeeded,
                size = result.bytesAfter,
                group = Session.group,
                fio = Session.fio
            )
        )

        Session.result = result
        val resultIntent = Intent(this, ResultActivity::class.java)
            .putExtra(ResultActivity.EXTRA_PATH, result.root.absolutePath)
        val contentIntent = android.app.PendingIntent.getActivity(
            this,
            0,
            resultIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val doneText = buildString {
            append(
                getString(
                    R.string.convert_notification_done_text,
                    result.succeeded,
                    result.total
                )
            )
            if (result.renamedCount > 0) {
                append('\n')
                append(
                    getString(
                        R.string.convert_notification_renamed,
                        result.renamedCount
                    )
                )
            }
        }
        AppNotifications.notifyCompleted(
            this,
            AppNotifications.completed(this, doneText, contentIntent)
        )
        startActivity(resultIntent)
        finish()
    }

    private fun onFailed(error: Throwable) {
        if (isDestroyed) return
        AppNotifications.cancel(this)
        tvPercent.text = "!"
        tvStatus.text = error.message ?: getString(R.string.error_unknown)
        btnCancel.isEnabled = true
        btnCancel.text = getString(R.string.action_back)
        btnCancel.setOnClickListener { finish() }
    }

    private fun onCancelled() {
        if (isDestroyed) return
        AppNotifications.cancel(this)
        Session.reset()
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        cancelled.set(true)
        super.onBackPressed()
        AppNotifications.cancel(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
        if (isFinishing) AppNotifications.cancel(this)
    }
}
