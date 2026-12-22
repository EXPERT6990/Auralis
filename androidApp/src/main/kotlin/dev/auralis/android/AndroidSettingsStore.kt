package dev.auralis.android

import android.content.Context
import dev.auralis.core.model.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists all Auralis settings & visualizer params locally on Android (`filesDir/auralis_settings.json`).
 */
object AndroidSettingsStore {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private fun file(context: Context): File = File(context.filesDir, "auralis_settings.json")

    fun save(context: Context, settings: AppSettings) {
        val _ignored = runCatching {
            file(context).writeText(json.encodeToString(settings))
        }
    }

    fun load(context: Context): AppSettings = runCatching {
        val f = file(context)
        if (!f.exists()) return AppSettings()
        json.decodeFromString<AppSettings>(f.readText())
    }.getOrDefault(AppSettings())
}
