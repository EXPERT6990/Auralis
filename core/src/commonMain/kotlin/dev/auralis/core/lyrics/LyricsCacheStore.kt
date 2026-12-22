package dev.auralis.core.lyrics

/**
 * OS-agnostic persistent cache contract for fetched lyrics.
 *
 * Implementations live in platform hosts (`desktopApp`, `androidApp`) so `core/commonMain`
 * stays free of filesystem APIs.
 */
interface LyricsCacheStore {
    fun get(key: String): LyricsResult?
    fun put(key: String, result: LyricsResult)
    fun clear()
    fun entryCount(): Int = 0
}

/**
 * Pure-Kotlin cache key and deterministic filename helpers shared across JVM and Android.
 */
object LyricsCacheKeys {
    fun keyFor(artist: String, title: String): String =
        "${artist.trim().lowercase()}|${title.trim().lowercase()}"

    /**
     * Produces a filesystem-safe, collision-resistant filename using 64-bit FNV-1a hex.
     */
    fun safeFileName(key: String): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL
        val prime = 0x100000001b3L
        for (byte in key.encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xFFL)
            hash *= prime
        }
        val hex = hash.toULong().toString(16).padStart(16, '0')
        return "lyrics_$hex.json"
    }
}
