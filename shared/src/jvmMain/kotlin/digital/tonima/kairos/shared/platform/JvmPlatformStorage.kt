package digital.tonima.kairos.shared.platform

import java.io.File
import java.io.IOException

class JvmPlatformStorage : PlatformStorage {
    private val baseDir: File by lazy {
        val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
        val dir =
            when (DesktopOs.current()) {
                DesktopOs.MACOS -> File(home, "Library/Application Support/Kairos")
                DesktopOs.WINDOWS -> {
                    val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: home
                    File(appData, "Kairos")
                }
                DesktopOs.LINUX -> {
                    val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                    if (xdg != null) File(xdg, "kairos") else File(home, ".local/share/kairos")
                }
            }
        if (!dir.exists()) {
            dir.mkdirs()
        }
        dir
    }

    override fun readText(fileName: String): String? {
        val file = File(baseDir, fileName)
        if (!file.exists()) return null
        return try {
            file.readText(Charsets.UTF_8)
        } catch (_: IOException) {
            null
        }
    }

    override fun writeText(
        fileName: String,
        content: String,
    ): Boolean =
        try {
            val file = File(baseDir, fileName)
            file.parentFile?.mkdirs()
            file.writeText(content, Charsets.UTF_8)
            true
        } catch (_: IOException) {
            false
        }

    override fun storageDirectoryPath(): String = baseDir.absolutePath
}
