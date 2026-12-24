package dev.auralis.android

import android.content.Context
import dev.auralis.core.model.AppSettings
import dev.auralis.core.model.NcsParams
import dev.auralis.core.model.PresetId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists all Auralis settings & visualizer params locally on Android (`filesDir/auralis_settings.json`).
 * Defaults to lightweight `NCS Lite` on fresh Android installs.
 */
object AndroidSettingsStore {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private fun defaultAndroidSettings(): AppSettings = AppSettings(
        params = NcsParams.lowEndNcs(),
        selectedPresetName = PresetId.LOW_END_NCS.name,
    )

    private fun file(context: Context): File = File(context.filesDir, "auralis_settings.json")

    fun save(context: Context, settings: AppSettings) {
        val _ignored = runCatching {
            file(context).writeText(json.encodeToString(settings))
        }
    }

    fun load(context: Context): AppSettings = runCatching {
        val f = file(context)
        if (!f.exists()) return defaultAndroidSettings()
        json.decodeFromString<AppSettings>(f.readText())
    }.getOrDefault(defaultAndroidSettings())
}
