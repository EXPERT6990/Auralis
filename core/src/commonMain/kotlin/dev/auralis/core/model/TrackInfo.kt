package dev.auralis.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LyricSyncType {
    WORD,
    LINE,
    PLAIN,
    INSTRUMENTAL,
}

@Serializable
data class LyricWord(
    val text: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isBackground: Boolean = false,
    val isInterpolated: Boolean = false,
)

@Serializable
data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val endTimeMs: Long = timestampMs + 3_500L,
    val words: List<LyricWord> = emptyList(),
    val isBackground: Boolean = false,
)

@Serializable
data class TrackInfo(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val updatedAtMs: Long = 0L,
    val sourceApp: String = "",
    val hasReliablePosition: Boolean = true,
) {
    /** Smoothly interpolates playback position when playing between OS media polls. */
    fun interpolatedPositionMs(nowMonotonicMs: Long): Long {
        if (!isPlaying || updatedAtMs <= 0L) return positionMs.coerceAtLeast(0L)
        val delta = (nowMonotonicMs - updatedAtMs).coerceAtLeast(0L)
        val raw = positionMs + delta
        return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw
    }
}
