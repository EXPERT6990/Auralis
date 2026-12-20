package dev.auralis.core.lyrics

import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.LyricSyncType
import dev.auralis.core.model.LyricWord

/**
 * Parses Apple/BetterLyrics TTML word-by-word lyrics (`<p begin=... end=...><span begin=... end=...>word</span></p>`).
 * Cleanly ported from proven logic in LyricsPulse.
 */
object TtmlParser {
    private val paragraphRegex = Regex("""<p\b([^>]*)>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val spanRegex = Regex("""<span\b([^>]*)>(.*?)</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val attrRegex = Regex("""([\w:-]+)\s*=\s*["']([^"']*)["']""")
    private val xmlTagRegex = Regex("""<[^>]+>""")

    data class ParsedTtml(
        val syncType: LyricSyncType,
        val lines: List<LyricLine>,
    )

    fun parse(rawTtml: String): ParsedTtml {
        val lines = mutableListOf<LyricLine>()
        var hasWordSpans = false

        for (pMatch in paragraphRegex.findAll(rawTtml)) {
            val attrs = parseAttrs(pMatch.groupValues[1])
            val body = pMatch.groupValues[2]
            val beginMs = parseTimeExpr(attrs["begin"]) ?: continue
            val endMs = parseTimeExpr(attrs["end"])
                ?: parseTimeExpr(attrs["dur"])?.let { beginMs + it }
                ?: (beginMs + 3_500L)
            val role = attrs["ttm:role"] ?: attrs["role"]
            val isBgLine = role.equals("x-bg", ignoreCase = true)

            val timedWords = mutableListOf<LyricWord>()
            for (sMatch in spanRegex.findAll(body)) {
                val sAttrs = parseAttrs(sMatch.groupValues[1])
                val sRole = sAttrs["ttm:role"] ?: sAttrs["role"]
                if (sRole.equals("x-translation", ignoreCase = true)) continue
                val wordBegin = parseTimeExpr(sAttrs["begin"])
                val wordEnd = parseTimeExpr(sAttrs["end"])
                    ?: parseTimeExpr(sAttrs["dur"])?.let { (wordBegin ?: beginMs) + it }
                val rawWord = decodeXml(sMatch.groupValues[2].replace(xmlTagRegex, "")).trim()
                if (rawWord.isNotEmpty() && wordBegin != null) {
                    hasWordSpans = true
                    timedWords += LyricWord(
                        text = rawWord,
                        startTimeMs = wordBegin,
                        endTimeMs = (wordEnd ?: (wordBegin + 250L)).coerceAtLeast(wordBegin + 40L),
                        isBackground = isBgLine || sRole.equals("x-bg", ignoreCase = true),
                        isInterpolated = false,
                    )
                }
            }

            val cleanText = if (timedWords.isNotEmpty()) {
                timedWords.joinToString(" ") { it.text }
            } else {
                decodeXml(body.replace(xmlTagRegex, " ")).replace(Regex("""\s+"""), " ").trim()
            }

            if (cleanText.isNotEmpty()) {
                val finalWords = if (timedWords.isNotEmpty()) {
                    timedWords
                } else {
                    LrcParser.interpolateWords(cleanText, beginMs, endMs)
                }
                lines += LyricLine(
                    timestampMs = beginMs,
                    endTimeMs = endMs.coerceAtLeast(beginMs + 150L),
                    text = cleanText,
                    words = finalWords,
                    isBackground = isBgLine,
                )
            }
        }

        val sorted = lines.sortedBy { it.timestampMs }
        val syncType = when {
            sorted.isEmpty() -> LyricSyncType.PLAIN
            hasWordSpans -> LyricSyncType.WORD
            else -> LyricSyncType.LINE
        }
        return ParsedTtml(syncType = syncType, lines = sorted)
    }

    internal fun parseTimeExpr(expr: String?): Long? {
        val raw = expr?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.endsWith("ms", ignoreCase = true)) {
            return raw.dropLast(2).toDoubleOrNull()?.toLong()
        }
        if (raw.endsWith("s", ignoreCase = true)) {
            return raw.dropLast(1).toDoubleOrNull()?.let { (it * 1_000.0).toLong() }
        }
        val parts = raw.split(':')
        return when (parts.size) {
            1 -> parts[0].toDoubleOrNull()?.let { (it * 1_000.0).toLong() }
            2 -> {
                val min = parts[0].toLongOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                min * 60_000L + (sec * 1_000.0).toLong()
            }
            3 -> {
                val hr = parts[0].toLongOrNull() ?: return null
                val min = parts[1].toLongOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                hr * 3_600_000L + min * 60_000L + (sec * 1_000.0).toLong()
            }
            else -> null
        }
    }

    private fun parseAttrs(raw: String): Map<String, String> =
        attrRegex.findAll(raw).associate { it.groupValues[1] to it.groupValues[2] }

    private fun decodeXml(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
}
