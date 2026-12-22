package dev.auralis.desktop

import dev.auralis.core.lyrics.LyricsCacheKeys
import dev.auralis.core.lyrics.LyricsCacheStore
import dev.auralis.core.lyrics.LyricsResult
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * On-disk JSON lyrics cache for Desktop (`$XDG_CACHE_HOME/auralis/lyrics` or `~/.cache/auralis/lyrics`).
 */
class DesktopLyricsCacheStore(
    private val baseDir: File? = null,
    private val maxEntries: Int = 200,
) : LyricsCacheStore {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun cacheDir(): File {
        if (baseDir != null) return baseDir
        val xdg = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
        val base = if (xdg != null) File(xdg) else File(System.getProperty("user.home"), ".cache")
        return File(base, "auralis/lyrics")
    }

    override fun get(key: String): LyricsResult? = synchronized(lock) {
        val file = File(cacheDir(), LyricsCacheKeys.safeFileName(key))
        if (!file.isFile) return null
        return runCatching {
            val decoded = json.decodeFromString<LyricsResult>(file.readText())
            file.setLastModified(System.currentTimeMillis())
            decoded
        }.getOrElse {
            file.delete()
            null
        }
    }

    override fun put(key: String, result: LyricsResult) {
        synchronized(lock) {
            val dir = cacheDir()
            val target = File(dir, LyricsCacheKeys.safeFileName(key))
            val tmp = File(dir, "${target.name}.tmp")
            val _ignored = runCatching {
                dir.mkdirs()
                tmp.writeText(json.encodeToString(result))
                if (!tmp.renameTo(target)) {
                    target.writeText(tmp.readText())
                }
                target.setLastModified(System.currentTimeMillis())
                evictIfNeeded(dir)
            }
            if (tmp.exists()) {
                tmp.delete()
            }
        }
    }

    private fun evictIfNeeded(dir: File) {
        if (maxEntries <= 0) return
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()
        if (files.size <= maxEntries) return
        val toRemove = files.size - maxEntries
        files.sortedBy { it.lastModified() }.take(toRemove).forEach { it.delete() }
    }

    override fun clear() {
        synchronized(lock) {
            val _ignored = runCatching {
                val dir = cacheDir()
                if (dir.isDirectory) {
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile && (file.name.endsWith(".json") || file.name.endsWith(".tmp"))) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    override fun entryCount(): Int = synchronized(lock) {
        val dir = cacheDir()
        if (!dir.isDirectory) return 0
        dir.listFiles()?.count { it.isFile && it.name.endsWith(".json") } ?: 0
    }
}
