package mihon.desktop.ui.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter
import java.net.URI
import javax.swing.SwingUtilities

object FileDialogs {

    suspend fun chooseOpenFile(
        title: String,
        extensions: List<String> = emptyList(),
        initialDir: File? = null,
    ): File? = withContext(Dispatchers.IO) {
        var result: File? = null
        SwingUtilities.invokeAndWait {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                if (initialDir != null && initialDir.exists()) {
                    directory = initialDir.absolutePath
                }
                if (extensions.isNotEmpty()) {
                    val normalized = extensions.map { it.trimStart('.').lowercase() }.toSet()
                    filenameFilter = FilenameFilter { _, name ->
                        val ext = name.substringAfterLast('.', "").lowercase()
                        ext in normalized
                    }
                    // On Windows, FileDialog.setFile applies a native extension filter pattern.
                    file = normalized.joinToString(";") { "*.$it" }
                }
                isVisible = true
            }
            val selectedDir = dialog.directory
            val selectedFile = dialog.file
            dialog.dispose()
            if (selectedDir != null && selectedFile != null) {
                result = File(selectedDir, selectedFile)
            }
        }
        result
    }

    suspend fun chooseSaveFile(
        title: String,
        defaultFileName: String,
        extension: String? = null,
        initialDir: File? = null,
    ): File? = withContext(Dispatchers.IO) {
        var result: File? = null
        SwingUtilities.invokeAndWait {
            val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
                if (initialDir != null && initialDir.exists()) {
                    directory = initialDir.absolutePath
                }
                file = defaultFileName
                isVisible = true
            }
            val selectedDir = dialog.directory
            val selectedFile = dialog.file
            dialog.dispose()
            if (selectedDir != null && selectedFile != null) {
                val normalizedExt = extension?.trimStart('.')?.takeIf { it.isNotBlank() }
                val finalName = if (
                    normalizedExt != null &&
                    !selectedFile.endsWith(".$normalizedExt", ignoreCase = true)
                ) {
                    "$selectedFile.$normalizedExt"
                } else {
                    selectedFile
                }
                result = File(selectedDir, finalName)
            }
        }
        result
    }

    fun openInSystemBrowser(url: String): Boolean {
        return try {
            val uri = URI(url)
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri)
                true
            } else {
                openWithOsCommand(url)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openFolderInSystemExplorer(folder: File): Boolean {
        return try {
            folder.mkdirs()
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(folder)
                true
            } else {
                openWithOsCommand(folder.absolutePath)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun openWithOsCommand(target: String): Boolean {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val command = when {
            "win" in os -> listOf("cmd", "/c", "start", "", target)
            "mac" in os -> listOf("open", target)
            else -> listOf("xdg-open", target)
        }
        return try {
            ProcessBuilder(command).start()
            true
        } catch (_: Exception) {
            false
        }
    }
}
