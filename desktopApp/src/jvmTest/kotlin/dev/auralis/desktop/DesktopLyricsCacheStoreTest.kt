package dev.auralis.desktop

import dev.auralis.core.lyrics.LyricsResult
import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.LyricSyncType
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopLyricsCacheStoreTest {
    private fun sampleLyrics(text: String) = LyricsResult(
        lines = listOf(LyricLine(timestampMs = 1_000L, text = text, endTimeMs = 2_000L)),
        syncType = LyricSyncType.LINE,
        source = "LRCLIB",
    )

    @Test
    fun atomicWriteReloadCorruptDeleteAndClear() {
        val dir = Files.createTempDirectory("auralis-cache-test").toFile()
        try {
            val store = DesktopLyricsCacheStore(baseDir = dir, maxEntries = 10)
            store.put("artist|song", sampleLyrics("Hello"))
            assertEquals(1, store.entryCount())
            assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

            val reloaded = DesktopLyricsCacheStore(baseDir = dir, maxEntries = 10)
            val hit = reloaded.get("artist|song")
            assertNotNull(hit)
            assertEquals("Hello", hit.lines.first().text)

            // Corrupt the JSON file and verify auto-deletion.
            val jsonFile = dir.listFiles().orEmpty().first { it.name.endsWith(".json") }
            jsonFile.writeText("{not valid json")
            assertNull(reloaded.get("artist|song"))
            assertEquals(0, reloaded.entryCount())

            // Populate and clear.
            reloaded.put("a|1", sampleLyrics("One"))
            reloaded.put("a|2", sampleLyrics("Two"))
            assertEquals(2, reloaded.entryCount())
            reloaded.clear()
            assertEquals(0, reloaded.entryCount())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun evictsOldestEntriesWhenOverMaxEntries() {
        val dir = Files.createTempDirectory("auralis-cache-evict").toFile()
        try {
            val store = DesktopLyricsCacheStore(baseDir = dir, maxEntries = 2)
            store.put("a|1", sampleLyrics("One"))
            // Set distinct mtimes so eviction order is deterministic without sleeping.
            val filesAfter1 = dir.listFiles().orEmpty().filter { it.name.endsWith(".json") }
            filesAfter1.first().setLastModified(1_000_000L)

            store.put("a|2", sampleLyrics("Two"))
            val file2 = dir.listFiles().orEmpty().first {
                it.name.endsWith(".json") && it.absolutePath != filesAfter1.first().absolutePath
            }
            file2.setLastModified(2_000_000L)

            store.put("a|3", sampleLyrics("Three"))
            assertEquals(2, store.entryCount())
            assertNull(store.get("a|1"))
            assertNotNull(store.get("a|2"))
            assertNotNull(store.get("a|3"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
