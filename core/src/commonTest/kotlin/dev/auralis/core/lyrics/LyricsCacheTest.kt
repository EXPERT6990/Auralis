package dev.auralis.core.lyrics

import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.LyricSyncType
import dev.auralis.core.model.LyricWord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LyricsCacheTest {
    @Test
    fun safeFileNameIsDeterministicAndUnique() {
        val k1 = LyricsCacheKeys.keyFor("  Artist A ", "Song 1")
        val k2 = LyricsCacheKeys.keyFor("artist a", "song 1")
        val k3 = LyricsCacheKeys.keyFor("artist a", "song 2")
        assertEquals(k1, k2)
        assertEquals(LyricsCacheKeys.safeFileName(k1), LyricsCacheKeys.safeFileName(k2))
        assertNotEquals(LyricsCacheKeys.safeFileName(k1), LyricsCacheKeys.safeFileName(k3))
        assertTrue(LyricsCacheKeys.safeFileName(k1).matches(Regex("^lyrics_[0-9a-f]{16}\\.json$")))
    }

    @Test
    fun lyricsResultSerializesWithoutTransientFromCacheFlag() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val result = LyricsResult(
            lines = listOf(
                LyricLine(
                    timestampMs = 1_000L,
                    text = "Hello World",
                    endTimeMs = 3_000L,
                    words = listOf(
                        LyricWord("Hello", 1_000L, 2_000L),
                        LyricWord("World", 2_000L, 3_000L),
                    ),
                ),
            ),
            syncType = LyricSyncType.WORD,
            source = "BetterLyrics",
            fromCache = true,
        )
        val encoded = json.encodeToString(result)
        assertFalse(encoded.contains("fromCache"))
        val decoded = json.decodeFromString<LyricsResult>(encoded)
        assertEquals(LyricSyncType.WORD, decoded.syncType)
        assertEquals("BetterLyrics", decoded.source)
        assertFalse(decoded.fromCache)
        assertEquals(2, decoded.lines.first().words.size)
        assertEquals(2_000L, decoded.lines.first().words[1].startTimeMs)
    }
}
