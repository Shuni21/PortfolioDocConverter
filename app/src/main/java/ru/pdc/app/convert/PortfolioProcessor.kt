package ru.pdc.app.convert

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Собирает портфолио: копирует выбранные DOCX и готовые PDF, конвертирует
 * DOCX в PDF, раскладывает по структуре папок
 * (группа → ФИО → дисциплина → тип работы) и умеет упаковывать результат в ZIP.
 *
 * Работает полностью офлайн: ни одной сетевой операции.
 */
class PortfolioProcessor(private val context: Context) {

    data class Input(val uri: Uri, val displayName: String)

    data class FileReport(
        val path: String,
        val name: String,
        val bytesBefore: Long,
        val bytesAfter: Long,
        val error: String?,
        /** В имени файла «ПР» было заменено на «ПЗ». */
        val typeRenamed: Boolean = false
    )

    data class TreeNode(
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val depth: Int,
        val children: List<TreeNode>
    )

    data class Result(
        val root: File,
        val nodes: List<TreeNode>,
        val total: Int,
        val succeeded: Int,
        val reports: List<FileReport>,
        val bytesBefore: Long,
        val bytesAfter: Long
    ) {
        /** Сколько файлов получили замену «ПР» на «ПЗ» в имени. */
        val renamedCount: Int get() = reports.count { it.typeRenamed }
    }

    private val converter = DocxConverter()

    /**
     * @param onProgress колбэк (0..100, описание текущего шага)
     */
    fun process(
        group: String,
        fio: String,
        template: String,
        compressionLevel: Int,
        inputs: List<Input>,
        onProgress: (Int, String) -> Unit
    ): Result {
        val portfoliosDirectory = File(context.filesDir, "portfolios")
        if (!portfoliosDirectory.exists() && !portfoliosDirectory.mkdirs()) {
            throw IllegalStateException("Не удалось создать папку для портфолио")
        }
        val root = File(
            portfoliosDirectory,
            "portfolio_${System.currentTimeMillis()}_${UUID.randomUUID()}"
        )
        if (!root.mkdirs()) {
            throw IllegalStateException("Не удалось создать папку нового портфолио")
        }
        val staging = File(root, ".staging")
        if (!staging.mkdir()) {
            root.deleteRecursively()
            throw IllegalStateException("Не удалось подготовить временную папку")
        }

        val reports = ArrayList<FileReport>(inputs.size)
        var bytesBefore = 0L
        var bytesAfter = 0L
        var succeeded = 0

        try {
            inputs.forEachIndexed { index, input ->
                val percent = 10 + (index * 80) / inputs.size.coerceAtLeast(1)
                onProgress(percent, "Обрабатываем ${input.displayName}")

                val report = convertOne(group, fio, template, compressionLevel, input, root, staging)
                reports.add(report)
                bytesBefore += report.bytesBefore
                bytesAfter += report.bytesAfter
                if (report.error == null) succeeded++
            }

            onProgress(92, "Завершаем обработку файлов")
            staging.deleteRecursively()

            onProgress(96, "Формируем дерево портфолио")
            val nodes = buildTree(root, depth = 0)
            onProgress(100, "Готово")
            return Result(root, nodes, inputs.size, succeeded, reports, bytesBefore, bytesAfter)
        } catch (error: Throwable) {
            root.deleteRecursively()
            throw error
        }
    }

    private fun convertOne(
        group: String,
        fio: String,
        template: String,
        compressionLevel: Int,
        input: Input,
        root: File,
        staging: File
    ): FileReport {
        val name = input.displayName
        val isDocx = name.endsWith(".docx", ignoreCase = true)
        val isPdf = name.endsWith(".pdf", ignoreCase = true)

        if (!isDocx && !isPdf) {
            val reason = if (name.endsWith(".doc", ignoreCase = true)) {
                "Файл .doc не поддерживается — сохраните его как .docx"
            } else {
                "Поддерживаются файлы .docx и .pdf"
            }
            return FileReport(path = name, name = name, bytesBefore = 0, bytesAfter = 0, error = reason)
        }

        val parsed = FileNameParser.parse(name, template)
        // «ПР» в имени автоматически превращаем в «ПЗ».
        val layout = PortfolioLayout.resolve(parsed, group, fio)

        val temp = File(staging, "src_${System.nanoTime()}.${if (isPdf) "pdf" else "docx"}")
        val before: Long
        try {
            val source = context.contentResolver.openInputStream(input.uri)
                ?: return FileReport(name, name, 0, 0, "Не удалось открыть файл")
            source.use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            }
            before = temp.length()
        } catch (error: Exception) {
            temp.delete()
            return FileReport(name, name, 0, 0, error.message ?: "Не удалось прочитать файл")
        }

        // Готовый PDF просто перекладываем в структуру.
        val folder = layout.path.fold(root) { parent, part -> File(parent, sanitize(part)) }
        folder.mkdirs()
        val fixedName = WorkType.fixFileName(name, parsed.type)
        val typeRenamed = fixedName != name
        val baseName = fixedName.replace(Regex("\\.[A-Za-z]{2,8}$"), "")
        val target = File(folder, "${sanitize(baseName)}.pdf")
        val relativePath = (layout.path + target.name).joinToString("/")

        return try {
            if (isPdf) {
                temp.copyTo(target, overwrite = true)
            } else {
                converter.convert(temp, target, compressionLevel)
            }
            FileReport(
                path = relativePath,
                name = name,
                bytesBefore = before,
                bytesAfter = target.length(),
                error = null,
                typeRenamed = typeRenamed
            )
        } catch (error: Exception) {
            target.delete()
            FileReport(name, name, before, 0, error.message ?: "Ошибка конвертации")
        } finally {
            temp.delete()
        }
    }

    /** Имена папок не должны содержать запрещённых символов. */
    private fun sanitize(value: String): String {
        val cleaned = value.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return cleaned.ifBlank { "Без имени" }
    }

    /** Рекурсивно строит дерево папок и файлов для отображения на экране результата. */
    fun buildTree(directory: File, depth: Int): List<TreeNode> {
        val children = directory.listFiles() ?: return emptyList()
        return children
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .map { file ->
                if (file.isDirectory) {
                    val nested = buildTree(file, depth + 1)
                    TreeNode(file.name, true, nested.sumOf { it.size }, depth, nested)
                } else {
                    TreeNode(file.name, false, file.length(), depth, emptyList())
                }
            }
    }

    companion object {
        fun formatSize(bytes: Long): String = when {
            bytes >= 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f МБ", bytes / (1024.0 * 1024.0))
            bytes >= 1024 -> String.format(Locale.getDefault(), "%.1f КБ", bytes / 1024.0)
            else -> "$bytes Б"
        }

        /** Читает имя файла из SAF-URI. */
        fun displayName(context: Context, uri: Uri): String {
            return try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0 && cursor.moveToFirst()) {
                        cursor.getString(index) ?: uri.lastPathSegment ?: "Файл"
                    } else {
                        uri.lastPathSegment ?: "Файл"
                    }
                } ?: uri.lastPathSegment ?: "Файл"
            } catch (_: Exception) {
                uri.lastPathSegment ?: "Файл"
            }
        }

        /** Упаковывает каталог в ZIP. */
        fun zipDirectory(source: File, target: OutputStream) {
            ZipOutputStream(target.buffered()).use { zip ->
                zipDirectory(source, source, zip)
            }
        }

        private fun zipDirectory(root: File, current: File, zip: ZipOutputStream) {
            current.listFiles()?.forEach { file ->
                if (file.name.startsWith(".")) return@forEach
                val relative = file.relativeTo(root).invariantSeparatorsPath
                if (file.isDirectory) {
                    zip.putNextEntry(ZipEntry("$relative/"))
                    zip.closeEntry()
                    zipDirectory(root, file, zip)
                } else {
                    zip.putNextEntry(ZipEntry(relative))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }
}
