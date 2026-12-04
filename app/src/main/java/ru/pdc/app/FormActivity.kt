package ru.pdc.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import ru.pdc.app.convert.FileNameParser
import ru.pdc.app.convert.PortfolioProcessor
import ru.pdc.app.convert.WorkType
import ru.pdc.app.data.AppSettings

class FormActivity : AppCompatActivity() {

    private lateinit var etGroup: EditText
    private lateinit var etFio: EditText
    private lateinit var tvEmpty: TextView
    private lateinit var tvError: TextView
    private lateinit var rvFiles: RecyclerView

    private val selected = mutableListOf<PortfolioProcessor.Input>()
    private lateinit var adapter: FilesAdapter

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val existing = selected.map { it.uri }.toHashSet()
            uris.forEach { uri ->
                // Град временный: без сохранения доступа файлы перестают
                // открываться после пересоздания экрана.
                try {
                    contentResolver.takePersistableUriPermission(
                        uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Провайдер не поддерживает — попробуем прочитать как есть.
                }
                if (existing.add(uri)) {
                    selected.add(
                        PortfolioProcessor.Input(uri, PortfolioProcessor.displayName(this, uri))
                    )
                }
            }
            renderFiles()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_form)

        etGroup = findViewById(R.id.etGroup)
        etFio = findViewById(R.id.etFio)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvError = findViewById(R.id.tvFormError)
        rvFiles = findViewById(R.id.rvFiles)

        adapter = FilesAdapter(emptyList())
        rvFiles.layoutManager = LinearLayoutManager(this)
        rvFiles.adapter = adapter

        findViewById<MaterialButton>(R.id.btnAddFiles).setOnClickListener {
            pickFiles.launch(arrayOf("*/*"))
        }

        findViewById<MaterialButton>(R.id.btnDone).setOnClickListener { submit() }

        renderFiles()
    }

    private fun renderFiles() {
        adapter = FilesAdapter(selected.map { it.displayName })
        rvFiles.adapter = adapter
        tvEmpty.visibility = if (selected.isEmpty()) View.VISIBLE else View.GONE

        val messages = mutableListOf<String>()

        val unsupported = selected.count {
            !it.displayName.endsWith(".docx", ignoreCase = true) &&
                !it.displayName.endsWith(".pdf", ignoreCase = true)
        }
        if (unsupported > 0) {
            messages += getString(R.string.error_not_docx) + " ($unsupported)"
        }

        // Файлы с типом «ПР» нужно переименовать (правильно — «ПЗ»).
        val template = AppSettings(this).nameTemplate
        val rejected = selected.count {
            WorkType.isRejected(FileNameParser.parse(it.displayName, template).type)
        }
        if (rejected > 0) {
            messages += getString(R.string.form_error_rename, rejected)
        }

        if (messages.isEmpty()) hideError() else showError(messages.joinToString("\n"))
    }

    private fun submit() {
        when {
            etGroup.text.isNullOrBlank() -> showError(getString(R.string.form_error_group))
            etFio.text.isNullOrBlank() -> showError(getString(R.string.form_error_fio))
            selected.isEmpty() -> showError(getString(R.string.form_error_files))
            else -> {
                Session.group = etGroup.text.toString().trim()
                Session.fio = etFio.text.toString().trim()
                Session.inputs = selected.toList()
                Session.result = null
                startActivity(Intent(this, ConversionActivity::class.java))
                finish()
            }
        }
    }

    private fun showError(message: String) {
        tvError.text = message
        tvError.visibility = View.VISIBLE
    }

    private fun hideError() {
        tvError.visibility = View.GONE
    }
}
