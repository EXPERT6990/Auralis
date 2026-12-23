package dev.auralis.core.lyrics

import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.LyricSyncType
import dev.auralis.core.model.TrackInfo
import dev.auralis.core.platform.httpGetText
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

@Serializable
private data class LrclibEntry(
    val trackName: String = "",
    val artistName: String = "",
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val instrumental: Boolean = false,
)

@Serializable
private data class BetterLyricsResponse(
    val ttml: String? = null,
    val lyrics: String? = null,
)

@Serializable
private data class SimpMusicLyricEntry(
    val syncedLyrics: String? = null,
    val richSyncLyrics: String? = null,
    val plainLyrics: String? = null,
    val plainLyric: String? = null,
)

@Serializable
data class LyricsResult(
    val lines: List<LyricLine>,
    val syncType: LyricSyncType,
    val source: String = "lrclib",
    @Transient val fromCache: Boolean = false,
) {
    val isSynced: Boolean get() = syncType == LyricSyncType.WORD || syncType == LyricSyncType.LINE
    val isWordSynced: Boolean get() = syncType == LyricSyncType.WORD
    val isInstrumental: Boolean get() = syncType == LyricSyncType.INSTRUMENTAL
}

/**
 * Multi-provider synced lyrics repository prioritizing true word-by-word sources:
 * 1. BetterLyrics (TTML word-by-word)
 * 2. SimpMusic Lyrics API (Enhanced / rich-sync LRC)
 * 3. LRCLIB (line-synced LRC with smooth interpolated word timings)
 *
 * Optionally backed by an OS-agnostic [LyricsCacheStore] for instant offline replay.
 */
class LrclibLyricsRepository(
    private val fetcher: suspend (String) -> String? = ::httpGetText,
    private val diskCache: LyricsCacheStore? = null,
    private val cache: MutableMap<String, LyricsResult> = mutableMapOf(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun clearCache() {
        cache.clear()
        diskCache?.clear()
    }

    fun cachedCount(): Int = diskCache?.entryCount() ?: cache.size

    /** Fast memory-then-disk cache lookup without hitting the network. */
    fun getCached(track: TrackInfo): LyricsResult? {
        val title = track.title.trim()
        val artist = track.artist.trim()
        if (title.isEmpty()) return null
        val key = LyricsCacheKeys.keyFor(artist, title)
        cache[key]?.let { return it.copy(fromCache = true) }
        diskCache?.get(key)?.let { cached ->
            if (cached.lines.isNotEmpty() || cached.isInstrumental) {
                cache[key] = cached
                return cached.copy(fromCache = true)
            }
        }
        return null
    }

    suspend fun fetchLyrics(track: TrackInfo): LyricsResult? {
        val title = track.title.trim()
        val artist = track.artist.trim()
        if (title.isEmpty()) return null

        val key = LyricsCacheKeys.keyFor(artist, title)
        getCached(track)?.let { return it }

        val best = coroutineScope {
            val betterDeferred = async { fetchBetterLyrics(title, artist, track.durationMs) }
            val simpDeferred = async { fetchSimpMusicLyrics(title, artist) }
            val lrclibDeferred = async { fetchLrclib(track) }

            val better = betterDeferred.await()
            if (better != null && better.isWordSynced) return@coroutineScope better

            val simp = simpDeferred.await()
            if (simp != null && simp.isWordSynced) return@coroutineScope simp

            val lrc = lrclibDeferred.await()
            better?.takeIf { it.isSynced }
                ?: simp?.takeIf { it.isSynced }
                ?: lrc?.takeIf { it.isSynced || it.isInstrumental }
                ?: better
                ?: simp
                ?: lrc
        } ?: return null

        if (best.lines.isNotEmpty() || best.isInstrumental) {
            cache[key] = best
            diskCache?.put(key, best)
        }
        return best
    }

    private suspend fun fetchBetterLyrics(title: String, artist: String, durationMs: Long): LyricsResult? {
        val url = buildString {
            append("https://lyrics-api.boidu.dev/getLyrics?s=")
            append(encodeQueryComponent(title))
            if (artist.isNotEmpty()) {
                append("&a=")
                append(encodeQueryComponent(artist))
            }
            if (durationMs > 0L) {
                append("&d=")
                append((durationMs / 1_000L).coerceAtLeast(1L))
            }
        }
        val body = fetcher(url)?.takeIf { it.isNotBlank() } ?: return null
        val dto = runCatching { json.decodeFromString<BetterLyricsResponse>(body) }.getOrNull() ?: return null
        val ttml = dto.ttml?.takeIf { it.contains("<p", ignoreCase = true) } ?: dto.lyrics?.takeIf { it.contains("<p", ignoreCase = true) }
        if (ttml != null) {
            val parsed = TtmlParser.parse(ttml)
            if (parsed.lines.isNotEmpty()) {
                return LyricsResult(lines = parsed.lines, syncType = parsed.syncType, source = "BetterLyrics")
            }
        }
        return null
    }

    private suspend fun fetchSimpMusicLyrics(title: String, artist: String): LyricsResult? {
        val q = "$artist $title".trim()
        val body = fetcher("https://api-lyrics.simpmusic.org/v1/search?q=${encodeQueryComponent(q)}")
            ?.takeIf { it.isNotBlank() } ?: return null
        val entries = runCatching {
            if (body.trimStart().startsWith("[")) {
                json.decodeFromString<List<SimpMusicLyricEntry>>(body)
            } else {
                listOf(json.decodeFromString<SimpMusicLyricEntry>(body))
            }
        }.getOrNull() ?: return null

        for (entry in entries) {
            val rich = entry.richSyncLyrics?.takeIf { it.isNotBlank() }
            if (rich != null) {
                val parsed = LrcParser.parseDetailed(rich)
                if (parsed.lines.isNotEmpty()) {
                    return LyricsResult(parsed.lines, parsed.syncType, source = "SimpMusic")
                }
            }
            val synced = entry.syncedLyrics?.takeIf { it.isNotBlank() }
            if (synced != null) {
                val parsed = LrcParser.parseDetailed(synced)
                if (parsed.lines.isNotEmpty()) {
                    return LyricsResult(parsed.lines, parsed.syncType, source = "SimpMusic")
                }
            }
        }
        return null
    }

    private suspend fun fetchLrclib(track: TrackInfo): LyricsResult? {
        val title = track.title.trim()
        val artist = track.artist.trim()
        val query = buildString {
            append("https://lrclib.net/api/get?track_name=")
            append(encodeQueryComponent(title))
            if (artist.isNotEmpty()) {
                append("&artist_name=")
                append(encodeQueryComponent(artist))
            }
            if (track.album.isNotBlank()) {
                append("&album_name=")
                append(encodeQueryComponent(track.album))
            }
            if (track.durationMs > 0L) {
                append("&duration=")
                append((track.durationMs / 1_000L).coerceAtLeast(1L))
            }
        }

        val body = fetcher(query)
            ?: fetcher("https://lrclib.net/api/search?q=${encodeQueryComponent("$artist $title".trim())}")
            ?: return null

        val entry = if (body.trimStart().startsWith("[")) {
            runCatching { json.decodeFromString<List<LrclibEntry>>(body).firstOrNull() }.getOrNull()
        } else {
            runCatching { json.decodeFromString<LrclibEntry>(body) }.getOrNull()
        } ?: return null

        if (entry.instrumental) {
            return LyricsResult(emptyList(), syncType = LyricSyncType.INSTRUMENTAL, source = "LRCLIB")
        }
        val synced = entry.syncedLyrics?.takeIf { it.isNotBlank() }
        if (synced != null) {
            val parsed = LrcParser.parseDetailed(synced)
            if (parsed.lines.isNotEmpty()) {
                return LyricsResult(parsed.lines, parsed.syncType, source = "LRCLIB")
            }
        }
        val plain = entry.plainLyrics?.takeIf { it.isNotBlank() } ?: return null
        val plainLines = plain.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, text -> LyricLine(timestampMs = idx.toLong(), text = text) }
            .toList()
        return LyricsResult(plainLines, syncType = LyricSyncType.PLAIN, source = "LRCLIB")
    }

    private fun encodeQueryComponent(value: String): String = buildString {
        for (byte in value.encodeToByteArray()) {
            val ch = byte.toInt() and 0xFF
            if (
                ch in 'a'.code..'z'.code ||
                ch in 'A'.code..'Z'.code ||
                ch in '0'.code..'9'.code ||
                ch == '-'.code || ch == '_'.code || ch == '.'.code || ch == '~'.code
            ) {
                append(ch.toChar())
            } else {
                append('%')
                append("0123456789ABCDEF"[ch ushr 4])
                append("0123456789ABCDEF"[ch and 0x0F])
            }
        }
    }
}
