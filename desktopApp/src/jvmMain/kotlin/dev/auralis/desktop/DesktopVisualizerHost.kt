package dev.auralis.desktop

import dev.auralis.core.model.AppSettings
import dev.auralis.core.model.NcsParams
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists presets to `~/.config/auralis/preset.json` (shared with `visualizer-core`)
 * and full UI settings to `~/.config/auralis/settings.json`.
 */
object DesktopPresetStore {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private fun configDir(): File {
        val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
        val base = if (xdg != null) File(xdg) else File(System.getProperty("user.home"), ".config")
        return File(base, "auralis")
    }

    fun presetFile(): File = File(configDir(), "preset.json")

    fun settingsFile(): File = File(configDir(), "settings.json")

    fun save(params: NcsParams) {
        writeAtomically(presetFile(), json.encodeToString(params))
    }

    fun load(): NcsParams? = runCatching {
        val file = presetFile()
        if (!file.exists()) return null
        json.decodeFromString<NcsParams>(file.readText())
    }.getOrNull()

    fun saveSettings(settings: AppSettings) {
        writeAtomically(settingsFile(), json.encodeToString(settings))
        save(settings.params)
    }

    private fun writeAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            val _d = tmp.delete()
        }
    }

    fun loadSettings(): AppSettings = runCatching {
        val file = settingsFile()
        if (file.exists()) {
            json.decodeFromString<AppSettings>(file.readText())
        } else {
            AppSettings(params = load() ?: NcsParams.fluidEdge())
        }
    }.getOrDefault(AppSettings())
}

/**
 * Launches and stops the standalone Rust `wgpu` visualizer process (`auralis-preview`),
 * feeding it the live-reloaded preset JSON file written by Compose.
 *
 * This serves as Phase 3a before upgrading to direct JNI/FFM in-window surface embedding.
 */
class DesktopVisualizerHost {
    private var process: Process? = null

    fun isRunning(): Boolean = process?.isAlive == true

    fun start(params: NcsParams): Boolean {
        if (isRunning()) return true
        DesktopPresetStore.save(params)
        val binary = findPreviewBinary() ?: return false
        return runCatching {
            val proc = ProcessBuilder(
                binary.absolutePath,
                "--preset",
                DesktopPresetStore.presetFile().absolutePath,
            ).inheritIO().start()
            process = proc
            true
        }.getOrDefault(false)
    }

    fun stop() {
        process?.let { proc ->
            if (proc.isAlive) proc.destroy()
        }
        process = null
    }

    private fun findPreviewBinary(): File? {
        val exe = if (System.getProperty("os.name").orEmpty().lowercase().contains("win")) {
            "auralis-preview.exe"
        } else {
            "auralis-preview"
        }
        val candidates = listOf(
            File("visualizer-core/target/release/$exe"),
            File("visualizer-core/target/debug/$exe"),
            File("../visualizer-core/target/release/$exe"),
            File("../visualizer-core/target/debug/$exe"),
        )
        return candidates.firstOrNull { it.isFile && it.canExecute() }
    }
}
