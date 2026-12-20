package dev.auralis.core.platform

/**
 * Minimal OS-agnostic HTTP GET helper keeping `core/commonMain` free of platform networking deps.
 */
expect suspend fun httpGetText(url: String): String?

/**
 * Monotonic millisecond clock used for smooth lyric sync interpolation between polls.
 */
expect fun monotonicTimeMs(): Long
