package platform

import java.io.File

enum class Os { MAC, WINDOWS, LINUX, OTHER }

object Platform {
    val current: Os by lazy {
        val name = System.getProperty("os.name").lowercase()
        when {
            name.contains("mac") || name.contains("darwin") -> Os.MAC
            name.contains("win") -> Os.WINDOWS
            name.contains("nux") || name.contains("nix") -> Os.LINUX
            else -> Os.OTHER
        }
    }

    /** Per-OS user config directory for this app, created on demand. */
    fun configDir(): File {
        val home = System.getProperty("user.home")
        val dir = when (current) {
            Os.MAC -> File(home, "Library/Application Support/PetAssistant")
            Os.WINDOWS -> File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "PetAssistant")
            else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "PetAssistant")
        }
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
