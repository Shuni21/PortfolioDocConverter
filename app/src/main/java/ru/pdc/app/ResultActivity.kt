package ru.pdc.app

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import ru.pdc.app.convert.PortfolioProcessor
import ru.pdc.app.convert.PortfolioProcessor.TreeNode
import java.io.File

/**
 * Экран результата: дерево портфолио, статистика и действия над содержимым.
 *
 * По дереву можно работать прямо здесь:
 * - по папке — «Переименовать» / «Удалить»;
 * - по файлу — «Переместить в папку…» / «Удалить».
 * Все изменения выполняются на диске и попадают в ZIP.
 */
class ResultActivity : AppCompatActivity() {

    private var root: File? = null
    private var live: PortfolioProcessor.Result? = null
    private var reports: List<PortfolioProcessor.FileReport> = emptyList()

    private lateinit var tree: TreeView

    private val saveZip = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val directory = root ?: return@registerForActivityResult
        try {
            val output = contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException(getString(R.string.error_read_file))
            output.use { PortfolioProcessor.zipDirectory(directory, it) }
            toast(getString(R.string.result_download) + ": OK")
        } catch (error: Exception) {
            toast(error.message ?: getString(R.string.error_unknown))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_result)

        tree = findViewById(R.id.treeView)

        val path = intent.getStringExtra(EXTRA_PATH)
        val current = Session.result
        live = current?.takeIf { path == null || it.root.absolutePath == path }
        root = live?.root ?: path?.let { File(it) }

        val directory = root
        if (directory == null || !directory.exists()) {
            finish()
            return
        }

        reports = live?.reports.orEmpty()

        findViewById<MaterialButton>(R.id.btnDownload).setOnClickListener {
            val label = listOf(
                Session.group.ifBlank { null },
                Session.fio.ifBlank { null }
            ).filterNotNull().joinToString("_").ifBlank { directory.name }
            saveZip.launch(sanitizeName("Портфолио_$label.zip"))
        }

        render(directory)

        // Сообщаем, что в именах файлов «ПР» было заменено на «ПЗ».
        val renamed = live?.renamedCount ?: 0
        if (savedInstanceState == null && renamed > 0) {
            toast(getString(R.string.result_renamed, renamed))
        }
    }

    // ------------------------------------------------------------------
    // Отрисовка
    // ------------------------------------------------------------------

    private fun render(directory: File) {
        val processor = PortfolioProcessor(this)
        // Дерево всегда с диска — учитывает переименования, переносы и удаления.
        val nodes = processor.buildTree(directory, 0)

        findViewById<TextView>(R.id.tvStatDisciplines).text =
            countAtDepth(nodes, 2).toString()
        findViewById<TextView>(R.id.tvStatDocuments).text =
            countFiles(directory).toString()
        findViewById<TextView>(R.id.tvStatSize).text =
            PortfolioProcessor.formatSize(sumPortfolioSize(directory))

        tree.rows = buildRows(directory, flatten(nodes))
        tree.onRowClick = { row ->
            val relPath = row.relPath
            if (relPath != null) {
                if (row.isDirectory) folderActions(relPath) else fileActions(relPath)
            }
        }

        val failed = reports.filter { it.error != null }
        if (failed.isNotEmpty()) {
            findViewById<TextView>(R.id.tvErrorsTitle).visibility = View.VISIBLE
            val errorsView = findViewById<TextView>(R.id.tvErrors)
            errorsView.visibility = View.VISIBLE
            errorsView.text = failed.joinToString("\n") { "• ${it.name}: ${it.error}" }
        }
    }

    /** Плоский список строк дерева со связями родитель → последний потомок. */
    private fun buildRows(directory: File, flat: List<Pair<String, TreeNode>>): List<TreeView.Row> {
        if (flat.isEmpty()) {
            return listOf(TreeView.Row(directory.name, true, 0L, 0, null))
        }
        val rows = ArrayList<TreeView.Row>(flat.size)
        // stack[d] — индекс последней строки глубины d (родитель следующей строки).
        val stack = ArrayList<Int>()
        flat.forEach { (rel, node) ->
            val depth = rel.count { it == '/' }
            val index = rows.size
            val parent = if (depth > 0 && depth <= stack.size) stack[depth - 1] else -1
            rows.add(TreeView.Row(node.name, node.isDirectory, node.size, depth, rel, parent))
            if (parent >= 0) rows[parent].lastChild = index
            if (stack.size > depth) stack.subList(depth, stack.size).clear()
            stack.add(index)
        }
        return rows
    }

    private fun flatten(nodes: List<TreeNode>): List<Pair<String, TreeNode>> {
        val out = ArrayList<Pair<String, TreeNode>>()
        fun walk(prefix: String, list: List<TreeNode>) {
            list.forEach { node ->
                val rel = if (prefix.isEmpty()) node.name else "$prefix/${node.name}"
                out.add(rel to node)
                if (node.isDirectory) walk(rel, node.children)
            }
        }
        walk("", nodes)
        return out
    }

    /** Число папок на заданной глубине (0 — непосредственно в корне). */
    private fun countAtDepth(nodes: List<TreeNode>, depth: Int): Int =
        flatten(nodes).count { (rel, node) -> node.isDirectory && rel.count { it == '/' } == depth }

    // ------------------------------------------------------------------
    // Действия по папкам: переименование и удаление
    // ------------------------------------------------------------------

    private fun folderActions(relPath: String) {
        val name = relPath.substringAfterLast('/')
        val items = arrayOf(
            getString(R.string.action_rename),
            getString(R.string.action_delete)
        )
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> renameFolder(relPath)
                    1 -> confirmDeleteFolder(relPath)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun renameFolder(relPath: String) {
        val directory = root ?: return
        val old = File(directory, relPath)
        val oldName = old.name
        val parent = old.parentFile ?: directory

        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(oldName)
            setSelection(oldName.length)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.result_rename_folder)
            .setView(field)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                val newName = sanitizeName(field.text.toString().trim())
                if (newName.isBlank() || newName == oldName) return@setPositiveButton
                val target = File(parent, newName)
                if (target.exists()) {
                    toast(getString(R.string.result_error_exists))
                    return@setPositiveButton
                }
                if (!old.renameTo(target)) {
                    toast(getString(R.string.result_error_rename))
                    return@setPositiveButton
                }
                render(directory)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun confirmDeleteFolder(relPath: String) {
        val directory = root ?: return
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.result_delete_folder, relPath))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                val target = File(directory, relPath)
                if (target.deleteRecursively()) {
                    render(directory)
                } else {
                    toast(getString(R.string.result_error_delete))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    // ------------------------------------------------------------------
    // Действия по файлам: переименование, перенос и удаление
    // ------------------------------------------------------------------

    private fun fileActions(relPath: String) {
        val directory = root ?: return
        val file = File(directory, relPath)
        val folder = relPath.substringBeforeLast('/', "")
        val info = buildString {
            append(getString(R.string.result_file_size, PortfolioProcessor.formatSize(file.length())))
            if (folder.isNotEmpty()) {
                append('\n')
                append(getString(R.string.result_file_folder, folder))
            }
        }
        // Информация о файле и пункты меню показываем одним списком:
        // AlertDialog не умеет одновременно выводить setMessage и setItems.
        val rows = listOf(
            info,
            getString(R.string.action_rename),
            getString(R.string.action_move),
            getString(R.string.action_delete)
        )
        val adapter = object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_list_item_1,
            rows
        ) {
            override fun areAllItemsEnabled() = false

            override fun isEnabled(position: Int) = position > 0

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val text = view.findViewById<TextView>(android.R.id.text1)
                val pad = (16 * resources.displayMetrics.density).toInt()
                text.setPadding(pad, pad / 2, pad, pad / 2)
                if (position == 0) {
                    text.setTextColor(ContextCompat.getColor(this@ResultActivity, R.color.text_secondary))
                    text.textSize = 13f
                    text.isSingleLine = false
                } else {
                    text.setTextColor(ContextCompat.getColor(this@ResultActivity, R.color.text_primary))
                    text.textSize = 16f
                }
                return view
            }
        }
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setAdapter(adapter) { _, which ->
                when (which) {
                    1 -> renameFile(relPath)
                    2 -> moveFile(relPath)
                    3 -> confirmDeleteFile(relPath)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun renameFile(relPath: String) {
        val directory = root ?: return
        val old = File(directory, relPath)
        val oldName = old.name
        val parent = old.parentFile ?: directory

        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(oldName)
            setSelection(oldName.length)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.result_rename_file)
            .setView(field)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                val typed = sanitizeName(field.text.toString().trim())
                if (typed.isBlank()) return@setPositiveButton
                // Если расширение не указано, оставляем прежнее.
                val extension = old.extension
                val newName =
                    if (extension.isEmpty() || typed.lastIndexOf('.') > 0) typed
                    else "$typed.$extension"
                if (newName == oldName) return@setPositiveButton
                val target = File(parent, newName)
                if (target.exists()) {
                    toast(getString(R.string.result_error_exists))
                    return@setPositiveButton
                }
                if (!old.renameTo(target)) {
                    toast(getString(R.string.result_error_rename))
                    return@setPositiveButton
                }
                render(directory)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun moveFile(relPath: String) {
        val directory = root ?: return
        val currentParent = relPath.substringBeforeLast('/', "")
        val destinations = listDirectories(directory)
            .filter { (_, rel) -> rel != currentParent }
        if (destinations.isEmpty()) return

        val name = relPath.substringAfterLast('/')
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.result_move_title, name))
            .setItems(destinations.map { it.first }.toTypedArray()) { _, which ->
                val destRel = destinations[which].second
                val source = File(directory, relPath)
                val dest = File(directory, destRel)
                var target = File(dest, source.name)
                var attempt = 1
                while (target.exists()) {
                    val base = source.nameWithoutExtension
                    val ext = source.extension.let { if (it.isEmpty()) "" else ".$it" }
                    target = File(dest, "$base ($attempt)$ext")
                    attempt++
                }
                if (!source.renameTo(target)) {
                    toast(getString(R.string.result_error_move))
                    return@setItems
                }
                render(directory)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun confirmDeleteFile(relPath: String) {
        val directory = root ?: return
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.result_delete_file, relPath.substringAfterLast('/')))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                if (File(directory, relPath).delete()) {
                    render(directory)
                } else {
                    toast(getString(R.string.result_error_delete))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /** Все папки портфолио для диалога переноса: (подпись, относительный путь). */
    private fun listDirectories(directory: File): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add(getString(R.string.result_root_folder) to "")
        fun walk(dir: File) {
            dir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                ?.forEach {
                    val rel = it.relativeTo(directory).invariantSeparatorsPath
                    out.add(rel to rel)
                    walk(it)
                }
        }
        walk(directory)
        return out
    }

    // ------------------------------------------------------------------
    // Статистика
    // ------------------------------------------------------------------

    private fun countFiles(directory: File, extension: String? = null): Int {
        var count = 0
        directory.walkTopDown().forEach { file ->
            if (file.isFile && !file.name.startsWith(".")) {
                if (extension == null || file.extension.equals(extension, true)) count++
            }
        }
        return count
    }

    private fun sumPortfolioSize(directory: File): Long =
        directory.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .sumOf { it.length() }

    private fun sanitizeName(value: String): String =
        value.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_PATH = "path"
    }
}
