package dev.auralis.core.lyrics

import dev.auralis.core.model.LyricSyncType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LrcParserTest {
    @Test
    fun parsesTimestampsAndSorts() {
        val raw = """
            [ar:Test Artist]
            [00:12.50]Second line
            [00:02.00][00:25.100]Chorus
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(3, lines.size)
        assertEquals(2_000L, lines[0].timestampMs)
        assertEquals("Chorus", lines[0].text)
        assertEquals(12_500L, lines[1].timestampMs)
        assertEquals("Second line", lines[1].text)
        assertEquals(25_100L, lines[2].timestampMs)
        assertTrue(lines[1].words.isNotEmpty(), "standard LRC should interpolate word timings")
        assertTrue(lines[1].words.first().isInterpolated)
    }

    @Test
    fun parsesEnhancedLrcWordTimestamps() {
        val raw = "[00:10.00]<00:10.00>Said, <00:10.45>that <00:10.80>old <00:11.20>dream"
        val parsed = LrcParser.parseDetailed(raw)
        assertEquals(LyricSyncType.WORD, parsed.syncType)
        assertEquals(1, parsed.lines.size)
        assertEquals(4, parsed.lines[0].words.size)
        assertEquals("Said,", parsed.lines[0].words[0].text)
        assertEquals(10_450L, parsed.lines[0].words[1].startTimeMs)
        assertFalse(parsed.lines[0].words[0].isInterpolated)
    }

    @Test
    fun parsesTtmlWordByWordLyrics() {
        val ttml = """
            <tt><body><div>
              <p begin="00:01.000" end="00:04.000">
                <span begin="00:01.000" end="00:01.500">Hello</span>
                <span begin="00:01.500" end="00:02.200">world</span>
              </p>
            </div></body></tt>
        """.trimIndent()
        val parsed = TtmlParser.parse(ttml)
        assertEquals(LyricSyncType.WORD, parsed.syncType)
        assertEquals(1, parsed.lines.size)
        assertEquals("Hello world", parsed.lines[0].text)
        assertEquals(2, parsed.lines[0].words.size)
        assertEquals(1_500L, parsed.lines[0].words[1].startTimeMs)
        assertEquals(2_200L, parsed.lines[0].words[1].endTimeMs)
    }

    @Test
    fun findsActiveLineForPlaybackPosition() {
        val lines = LrcParser.parse(
            """
            [00:05.00]One
            [00:10.00]Two
            [00:20.00]Three
            """.trimIndent(),
        )
        assertEquals(-1, LrcParser.activeLineIndex(lines, 1_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 5_000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 15_000L))
        assertEquals(2, LrcParser.activeLineIndex(lines, 99_000L))
    }
}
