package dev.auralis.desktop

import dev.auralis.core.model.TrackInfo
import dev.auralis.core.platform.MediaSessionBridge
import dev.auralis.core.platform.monotonicTimeMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Linux MPRIS2 (org.mpris.MediaPlayer2.Player) media bridge using `gdbus`.
 *
 * Handles players like SimpMusic (`selemba1000`) whose MPRIS `Position` always returns `0`:
 * instead of resetting the clock back to 0 on every poll, it preserves a monotonic elapsed
 * anchor while the track keeps playing and marks `hasReliablePosition = false`.
 */
class LinuxMprisMediaBridge : MediaSessionBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _currentTrack = MutableStateFlow<TrackInfo?>(null)
    override val currentTrack: StateFlow<TrackInfo?> = _currentTrack.asStateFlow()

    private val stateLock = Any()
    private val listening = AtomicBoolean(false)
    private var pollJob: Job? = null

    private var lastTrackKey: String? = null
    private var lastReportedPosMs: Long = -1L
    private var lastAnchorPosMs: Long = 0L
    private var lastAnchorMonoMs: Long = 0L
    private var lastIsPlaying: Boolean = false
    private var sawAdvancingPosition: Boolean = false
    private var activeBusName: String? = null
    private var activeTrackId: String? = null

    private data class QueriedPlayer(
        val busName: String,
        val trackId: String?,
        val track: TrackInfo,
    )

    override fun start() {
        if (!listening.compareAndSet(false, true)) return
        pollJob = scope.launch {
            while (isActive && listening.get()) {
                val track = pollActivePlayer()
                if (listening.get()) {
                    _currentTrack.value = track
                }
                delay(if (track?.isPlaying == true) 400L else 1_200L)
            }
        }
    }

    override fun stop() {
        listening.set(false)
        pollJob?.cancel()
        pollJob = null
    }

    override fun seekTo(positionMs: Long) {
        val targetMs = positionMs.coerceAtLeast(0L)
        val (bus, trackId, optimistic) = synchronized(stateLock) {
            val currentBus = activeBusName
            val currentTrackId = activeTrackId
            val updatedTrack = if (sawAdvancingPosition) {
                val now = monotonicTimeMs()
                lastAnchorPosMs = targetMs
                lastAnchorMonoMs = now
                lastReportedPosMs = targetMs
                _currentTrack.value?.copy(
                    positionMs = targetMs,
                    updatedAtMs = now,
                )
            } else {
                null
            }
            Triple(currentBus, currentTrackId, updatedTrack)
        }
        if (optimistic != null) {
            _currentTrack.value = optimistic
        }
        if (bus == null || trackId.isNullOrBlank()) return
        val targetUs = targetMs * 1_000L
        scope.launch {
            runCommand(
                "gdbus", "call", "--session",
                "--dest", bus,
                "--object-path", "/org/mpris/MediaPlayer2",
                "--method", "org.mpris.MediaPlayer2.Player.SetPosition",
                trackId,
                targetUs.toString(),
            )
            delay(120L)
            if (listening.get()) {
                pollActivePlayer()?.let { _currentTrack.value = it }
            }
        }
    }

    override fun playPause() {
        callPlayerMethod("PlayPause")
    }

    override fun skipNext() {
        callPlayerMethod("Next")
    }

    override fun skipPrevious() {
        callPlayerMethod("Previous")
    }

    private fun callPlayerMethod(method: String) {
        val bus = synchronized(stateLock) { activeBusName } ?: return
        scope.launch {
            runCommand(
                "gdbus", "call", "--session",
                "--dest", bus,
                "--object-path", "/org/mpris/MediaPlayer2",
                "--method", "org.mpris.MediaPlayer2.Player.$method",
            )
            // Poll shortly after transport commands so UI updates promptly.
            delay(120L)
            if (listening.get()) {
                pollActivePlayer()?.let { _currentTrack.value = it }
            }
        }
    }

    private fun pollActivePlayer(): TrackInfo? {
        val players = listMprisBusNames()
        if (players.isEmpty()) {
            synchronized(stateLock) {
                resetAnchor()
                activeBusName = null
                activeTrackId = null
            }
            return null
        }

        var selected: QueriedPlayer? = null
        for (bus in players) {
            val queried = queryPlayer(bus) ?: continue
            if (queried.track.isPlaying && queried.track.title.isNotBlank()) {
                selected = queried
                break
            }
            if (selected == null && queried.track.title.isNotBlank()) {
                selected = queried
            }
        }

        return synchronized(stateLock) {
            val pick = selected
            if (pick == null) {
                resetAnchor()
                activeBusName = null
                activeTrackId = null
                null
            } else {
                activeBusName = pick.busName
                activeTrackId = pick.trackId
                stabiliseClock(pick.track)
            }
        }
    }

    private fun resetAnchor() {
        lastTrackKey = null
        lastReportedPosMs = -1L
        lastAnchorPosMs = 0L
        lastAnchorMonoMs = 0L
        lastIsPlaying = false
        sawAdvancingPosition = false
    }

    private fun stabiliseClock(raw: TrackInfo): TrackInfo {
        val now = monotonicTimeMs()
        val key = "${raw.sourceApp}|${raw.artist}|${raw.title}"

        if (key != lastTrackKey) {
            lastTrackKey = key
            lastReportedPosMs = raw.positionMs
            lastAnchorPosMs = raw.positionMs
            lastAnchorMonoMs = now
            lastIsPlaying = raw.isPlaying
            sawAdvancingPosition = raw.positionMs > 0L
            return raw.copy(
                positionMs = lastAnchorPosMs,
                updatedAtMs = lastAnchorMonoMs,
                hasReliablePosition = sawAdvancingPosition,
            )
        }

        val reportedChanged = raw.positionMs != lastReportedPosMs
        if (raw.positionMs > 0L && reportedChanged) {
            sawAdvancingPosition = true
        }

        if (sawAdvancingPosition) {
            // Player provides real MPRIS Position (Spotify, VLC, Firefox, mpv, etc.).
            val estimated = if (lastIsPlaying) {
                lastAnchorPosMs + (now - lastAnchorMonoMs).coerceAtLeast(0L)
            } else {
                lastAnchorPosMs
            }
            if (reportedChanged || abs(raw.positionMs - estimated) > 1_200L || raw.isPlaying != lastIsPlaying) {
                lastAnchorPosMs = raw.positionMs
                lastAnchorMonoMs = now
            }
        } else {
            // Player always reports Position = 0 (e.g. SimpMusic / selemba1000).
            // Keep our own monotonic elapsed clock running instead of resetting to 0 every poll!
            if (lastIsPlaying && !raw.isPlaying) {
                // Playing -> Paused: freeze elapsed time.
                lastAnchorPosMs += (now - lastAnchorMonoMs).coerceAtLeast(0L)
                lastAnchorMonoMs = now
            } else if (!lastIsPlaying && raw.isPlaying) {
                // Paused -> Playing: resume from frozen elapsed time.
                lastAnchorMonoMs = now
            }
        }

        lastReportedPosMs = raw.positionMs
        lastIsPlaying = raw.isPlaying

        return raw.copy(
            positionMs = lastAnchorPosMs,
            updatedAtMs = lastAnchorMonoMs,
            hasReliablePosition = sawAdvancingPosition,
        )
    }

    private fun listMprisBusNames(): List<String> {
        val out = runCommand(
            "gdbus", "call", "--session",
            "--dest", "org.freedesktop.DBus",
            "--object-path", "/org/freedesktop/DBus",
            "--method", "org.freedesktop.DBus.ListNames",
        ) ?: return emptyList()
        return BUS_NAME_REGEX.findAll(out).map { it.value }.distinct().toList()
    }

    private fun queryPlayer(busName: String): QueriedPlayer? {
        val statusOut = runCommand(
            "gdbus", "call", "--session",
            "--dest", busName,
            "--object-path", "/org/mpris/MediaPlayer2",
            "--method", "org.freedesktop.DBus.Properties.Get",
            "org.mpris.MediaPlayer2.Player", "PlaybackStatus",
        ) ?: return null

        val isPlaying = statusOut.contains("Playing", ignoreCase = true)

        val metaOut = runCommand(
            "gdbus", "call", "--session",
            "--dest", busName,
            "--object-path", "/org/mpris/MediaPlayer2",
            "--method", "org.freedesktop.DBus.Properties.Get",
            "org.mpris.MediaPlayer2.Player", "Metadata",
        ).orEmpty()

        val posOut = runCommand(
            "gdbus", "call", "--session",
            "--dest", busName,
            "--object-path", "/org/mpris/MediaPlayer2",
            "--method", "org.freedesktop.DBus.Properties.Get",
            "org.mpris.MediaPlayer2.Player", "Position",
        ).orEmpty()

        val title = extractStringField(metaOut, "xesam:title").orEmpty().trim()
        if (title.isEmpty()) return null

        val artists = extractStringArrayField(metaOut, "xesam:artist")
        val artist = if (artists.isNotEmpty()) {
            artists.joinToString(", ")
        } else {
            extractStringField(metaOut, "xesam:artist").orEmpty().trim()
        }
        val album = extractStringField(metaOut, "xesam:album").orEmpty().trim()
        val lengthUs = extractLongField(metaOut, "mpris:length") ?: 0L
        val posUs = extractSingleLong(posOut) ?: 0L
        val trackId = extractStringField(metaOut, "mpris:trackid")

        return QueriedPlayer(
            busName = busName,
            trackId = trackId,
            track = TrackInfo(
                title = title,
                artist = artist,
                album = album,
                durationMs = (lengthUs / 1_000L).coerceAtLeast(0L),
                positionMs = (posUs / 1_000L).coerceAtLeast(0L),
                isPlaying = isPlaying,
                updatedAtMs = monotonicTimeMs(),
                sourceApp = busName.removePrefix("org.mpris.MediaPlayer2."),
            ),
        )
    }

    private fun extractStringField(gvariant: String, key: String): String? {
        val pattern = Regex("""['"]${Regex.escape(key)}['"]\s*:\s*<\s*(['"])((?:\\.|(?!\1).)*)\1\s*>""")
        val match = pattern.find(gvariant) ?: return null
        return unescape(match.groupValues[2])
    }

    private fun extractStringArrayField(gvariant: String, key: String): List<String> {
        val arrayPattern = Regex("""['"]${Regex.escape(key)}['"]\s*:\s*<\s*\[(.*?)\]\s*>""")
        val content = arrayPattern.find(gvariant)?.groupValues?.getOrNull(1) ?: return emptyList()
        val itemPattern = Regex("""(['"])((?:\\.|(?!\1).)*)\1""")
        return itemPattern.findAll(content)
            .map { unescape(it.groupValues[2]).trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    private fun extractLongField(gvariant: String, key: String): Long? {
        val pattern = Regex("""['"]${Regex.escape(key)}['"]\s*:\s*<\s*(?:u?int64\s+|int32\s+)?(-?\d+)\s*>""")
        return pattern.find(gvariant)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun extractSingleLong(gvariant: String): Long? {
        val pattern = Regex("""<\s*(?:u?int64\s+)?(-?\d+)\s*>""")
        return pattern.find(gvariant)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun unescape(raw: String): String =
        raw.replace("\\'", "'").replace("\\\"", "\"").replace("\\\\", "\\")

    private fun runCommand(vararg args: String): String? = runCatching {
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        val ok = process.waitFor(900L, TimeUnit.MILLISECONDS)
        if (!ok) {
            process.destroyForcibly()
            return@runCatching null
        }
        if (process.exitValue() != 0) return@runCatching null
        process.inputStream.bufferedReader(Charsets.UTF_8).readText()
    }.getOrNull()

    companion object {
        private val BUS_NAME_REGEX = Regex("""org\.mpris\.MediaPlayer2\.[A-Za-z0-9_.\-]+""")
    }
}
