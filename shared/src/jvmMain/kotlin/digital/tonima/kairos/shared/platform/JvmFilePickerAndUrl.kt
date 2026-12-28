package digital.tonima.kairos.shared.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException
import java.net.URI

class JvmUrlOpener : PlatformUrlOpener {
    override fun openUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        return try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(trimmed))
                true
            } else {
                openWithOsCommand(trimmed)
            }
        } catch (_: Exception) {
            openWithOsCommand(trimmed)
        }
    }

    private fun openWithOsCommand(url: String): Boolean =
        try {
            val cmd =
                when (DesktopOs.current()) {
                    DesktopOs.MACOS -> listOf("open", url)
                    DesktopOs.WINDOWS -> listOf("cmd", "/c", "start", "", url)
                    DesktopOs.LINUX -> listOf("xdg-open", url)
                }
            ProcessBuilder(cmd).start()
            true
        } catch (_: IOException) {
            false
        }
}

class JvmFilePicker : PlatformFilePicker {
    override suspend fun pickTextFile(
        title: String,
        extensions: List<String>,
    ): String? =
        withContext(Dispatchers.IO) {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
            if (extensions.isNotEmpty()) {
                dialog.setFilenameFilter { _, name ->
                    extensions.any { ext -> name.endsWith(".$ext", ignoreCase = true) }
                }
            }
            dialog.isVisible = true
            val fileName = dialog.file
            val dir = dialog.directory
            dialog.dispose()
            if (fileName != null && dir != null) {
                try {
                    File(dir, fileName).readText(Charsets.UTF_8)
                } catch (_: IOException) {
                    null
                }
            } else {
                null
            }
        }

    override suspend fun saveTextFile(
        title: String,
        suggestedName: String,
        content: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
            dialog.file = suggestedName
            dialog.isVisible = true
            val fileName = dialog.file
            val dir = dialog.directory
            dialog.dispose()
            if (fileName != null && dir != null) {
                try {
                    File(dir, fileName).writeText(content, Charsets.UTF_8)
                    true
                } catch (_: IOException) {
                    false
                }
            } else {
                false
            }
        }
}
