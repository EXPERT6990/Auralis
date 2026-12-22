package dev.auralis.core.lyrics

import dev.auralis.core.model.LyricSyncType
import dev.auralis.core.model.TrackInfo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class InMemoryLyricsCacheStore : LyricsCacheStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val raw = mutableMapOf<String, String>()

    override fun get(key: String): LyricsResult? {
        val text = raw[key] ?: return null
        return runCatching { json.decodeFromString<LyricsResult>(text) }.getOrNull()
    }

    override fun put(key: String, result: LyricsResult) {
        raw[key] = json.encodeToString(result)
    }

    override fun clear() {
        raw.clear()
    }

    override fun entryCount(): Int = raw.size
}

class LyricsCacheRepositoryTest {
    @Test
    fun diskCacheHitSkipsNetworkAndClearInvalidates() = runBlocking {
        val disk = InMemoryLyricsCacheStore()
        var fetchCalls = 0
        val sampleTtml = """
            {"ttml":"<tt><body><div><p begin=\"00:01.000\" end=\"00:03.000\"><span begin=\"00:01.000\" end=\"00:02.000\">Hello</span> <span begin=\"00:02.000\" end=\"00:03.000\">World</span></p></div></body></tt>"}
        """.trimIndent()

        val track = TrackInfo(title = "Hello", artist = "Adele", durationMs = 180_000L)
        val firstRepo = LrclibLyricsRepository(
            fetcher = { url ->
                fetchCalls += 1
                if (url.contains("lyrics-api.boidu.dev")) sampleTtml else null
            },
            diskCache = disk,
        )

        val first = firstRepo.fetchLyrics(track)
        assertNotNull(first)
        assertFalse(first.fromCache)
        assertEquals(LyricSyncType.WORD, first.syncType)
        assertEquals("BetterLyrics", first.source)
        assertEquals(2, first.lines.first().words.size)
        assertEquals(1, disk.entryCount())
        assertTrue(fetchCalls >= 1)

        // New repository instance (cold memory cache) should hit disk cache with zero network calls.
        var secondFetchCalls = 0
        val secondRepo = LrclibLyricsRepository(
            fetcher = {
                secondFetchCalls += 1
                null
            },
            diskCache = disk,
        )
        val cached = secondRepo.fetchLyrics(track)
        assertNotNull(cached)
        assertTrue(cached.fromCache)
        assertEquals(0, secondFetchCalls)
        assertEquals(LyricSyncType.WORD, cached.syncType)
        assertEquals("BetterLyrics", cached.source)
        assertEquals("Hello", cached.lines.first().words[0].text)
        assertEquals(1_000L, cached.lines.first().words[0].startTimeMs)
        assertEquals(2_000L, cached.lines.first().words[1].startTimeMs)

        secondRepo.clearCache()
        assertEquals(0, disk.entryCount())
        assertEquals(0, secondRepo.cachedCount())
    }

    @Test
    fun emptyNonInstrumentalResultIsNotCached() = runBlocking {
        val disk = InMemoryLyricsCacheStore()
        val repo = LrclibLyricsRepository(
            fetcher = { url ->
                if (url.contains("lrclib.net/api/get")) {
                    """{"trackName":"Empty","artistName":"Artist","plainLyrics":"   ","instrumental":false}"""
                } else {
                    null
                }
            },
            diskCache = disk,
        )
        val result = repo.fetchLyrics(TrackInfo(title = "Empty", artist = "Artist"))
        assertEquals(null, result)
        assertEquals(0, disk.entryCount())
    }

    @Test
    fun instrumentalResultIsCached() = runBlocking {
        val disk = InMemoryLyricsCacheStore()
        val repo = LrclibLyricsRepository(
            fetcher = { url ->
                if (url.contains("lrclib.net/api/get")) {
                    """{"trackName":"Intro","artistName":"Band","instrumental":true}"""
                } else {
                    null
                }
            },
            diskCache = disk,
        )
        val first = repo.fetchLyrics(TrackInfo(title = "Intro", artist = "Band"))
        assertNotNull(first)
        assertTrue(first.isInstrumental)
        assertFalse(first.fromCache)
        assertEquals(1, disk.entryCount())

        val secondRepo = LrclibLyricsRepository(fetcher = { null }, diskCache = disk)
        val cached = secondRepo.fetchLyrics(TrackInfo(title = "Intro", artist = "Band"))
        assertNotNull(cached)
        assertTrue(cached.isInstrumental)
        assertTrue(cached.fromCache)
    }

    @Test
    fun cachedCountReflectsDiskStoreWhenPersistFails() = runBlocking {
        val readOnlyDisk = object : LyricsCacheStore {
            override fun get(key: String): LyricsResult? = null
            override fun put(key: String, result: LyricsResult) {
                // simulate failed disk write
            }
            override fun clear() {}
            override fun entryCount(): Int = 0
        }
        val repo = LrclibLyricsRepository(
            fetcher = { url ->
                if (url.contains("lrclib.net/api/get")) {
                    """{"trackName":"Intro","artistName":"Band","instrumental":true}"""
                } else {
                    null
                }
            },
            diskCache = readOnlyDisk,
        )
        assertNotNull(repo.fetchLyrics(TrackInfo(title = "Intro", artist = "Band")))
        assertEquals(0, repo.cachedCount())
    }
}
