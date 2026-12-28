package digital.tonima.kairos.shared.platform

enum class DesktopOs {
    MACOS,
    WINDOWS,
    LINUX,
    ;

    companion object {
        fun current(): DesktopOs {
            val osName = System.getProperty("os.name").orEmpty().lowercase()
            return when {
                osName.contains("mac") || osName.contains("darwin") -> MACOS
                osName.contains("win") -> WINDOWS
                else -> LINUX
            }
        }
    }
}
