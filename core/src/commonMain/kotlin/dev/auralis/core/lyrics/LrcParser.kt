package dev.auralis.core.lyrics

import dev.auralis.core.model.LyricLine
import dev.auralis.core.model.LyricSyncType
import dev.auralis.core.model.LyricWord

/**
 * Parses standard `.lrc` (`[mm:ss.xx] Line`) and Enhanced LRC (`<mm:ss.xx>word <mm:ss.yy>next`).
 * For standard line-synced LRC, evenly interpolates word timings across the line duration so
 * word-by-word rendering remains smooth on every track.
 */
object LrcParser {
    private val lineTimestampRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val wordTimestampRegex = Regex("""<(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?>""")

    data class ParsedLrc(
        val syncType: LyricSyncType,
        val lines: List<LyricLine>,
    )

    fun parse(raw: String): List<LyricLine> = parseDetailed(raw).lines

    fun parseDetailed(raw: String): ParsedLrc {
        val rawEntries = mutableListOf<Pair<Long, String>>()
        var hasWordTimestamps = false

        for (line in raw.lineSequence()) {
            val matches = lineTimestampRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val content = line.substring(matches.last().range.last + 1).trim()
            if (wordTimestampRegex.containsMatchIn(content)) {
                hasWordTimestamps = true
            }
            for (match in matches) {
                val ms = toMillis(match.groupValues[1], match.groupValues[2], match.groupValues[3]) ?: continue
                rawEntries.add(ms to content)
            }
        }

        val sorted = rawEntries.sortedBy { it.first }
        val lines = sorted.mapIndexed { idx, (startMs, rawBody) ->
            val nextStart = sorted.getOrNull(idx + 1)?.first
            val endMs = (nextStart?.minus(20L) ?: (startMs + 4_000L)).coerceAtLeast(startMs + 400L)

            val parsedWords = parseEnhancedWords(rawBody, endMs)
            val cleanText = if (parsedWords.isNotEmpty()) {
                parsedWords.joinToString(" ") { it.text }
            } else {
                rawBody.replace(wordTimestampRegex, "").replace(Regex("""\s+"""), " ").trim()
            }

            val finalWords = if (parsedWords.isNotEmpty()) {
                parsedWords
            } else if (cleanText.isNotEmpty()) {
                interpolateWords(cleanText, startMs, endMs)
            } else {
                emptyList()
            }

            LyricLine(
                timestampMs = startMs,
                endTimeMs = endMs,
                text = cleanText,
                words = finalWords,
            )
        }

        val syncType = when {
            lines.isEmpty() -> LyricSyncType.PLAIN
            hasWordTimestamps -> LyricSyncType.WORD
            else -> LyricSyncType.LINE
        }
        return ParsedLrc(syncType = syncType, lines = lines)
    }

    private fun parseEnhancedWords(body: String, fallbackEndMs: Long): List<LyricWord> {
        val matches = wordTimestampRegex.findAll(body).toList()
        if (matches.isEmpty()) return emptyList()

        val words = mutableListOf<LyricWord>()
        for (i in matches.indices) {
            val match = matches[i]
            val start = toMillis(match.groupValues[1], match.groupValues[2], match.groupValues[3]) ?: continue
            val textEnd = matches.getOrNull(i + 1)?.range?.first ?: body.length
            val text = body.substring(match.range.last + 1, textEnd).trim()
            if (text.isEmpty()) continue
            val nextStart = matches.getOrNull(i + 1)?.let {
                toMillis(it.groupValues[1], it.groupValues[2], it.groupValues[3])
            }
            val end = (nextStart ?: fallbackEndMs).coerceAtLeast(start + 60L)
            words += LyricWord(
                text = text,
                startTimeMs = start,
                endTimeMs = end,
                isInterpolated = false,
            )
        }
        return words
    }

    fun interpolateWords(text: String, startMs: Long, endMs: Long): List<LyricWord> {
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        val totalDuration = (endMs - startMs).coerceAtLeast(tokens.size * 80L)
        val weights = tokens.map { it.length.coerceAtLeast(2).toDouble() }
        val totalWeight = weights.sum().coerceAtLeast(1.0)

        var cursor = startMs.toDouble()
        return tokens.mapIndexed { idx, token ->
            val share = totalDuration * (weights[idx] / totalWeight)
            val wStart = cursor.toLong()
            val wEnd = if (idx == tokens.lastIndex) startMs + totalDuration else (cursor + share).toLong()
            cursor += share
            LyricWord(
                text = token,
                startTimeMs = wStart,
                endTimeMs = wEnd.coerceAtLeast(wStart + 50L),
                isInterpolated = true,
            )
        }
    }

    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= positionMs) active = i else break
        }
        return active
    }

    private fun toMillis(minStr: String, secStr: String, fracStr: String): Long? {
        val minutes = minStr.toLongOrNull() ?: return null
        val seconds = secStr.toLongOrNull() ?: return null
        val millis = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return minutes * 60_000L + seconds * 1_000L + millis
    }
}
