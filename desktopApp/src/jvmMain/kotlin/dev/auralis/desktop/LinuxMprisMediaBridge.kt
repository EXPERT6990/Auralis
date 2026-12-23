package dev.auralis.desktop

import dev.auralis.core.color.AlbumArtColorExtractor
import dev.auralis.core.color.AmbientColors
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
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.imageio.ImageIO
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.ImageInfo
import kotlin.math.abs
import kotlin.math.max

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
    private val _ambientColors = MutableStateFlow<AmbientColors?>(null)
    override val ambientColors: StateFlow<AmbientColors?> = _ambientColors.asStateFlow()

    private val stateLock = Any()
    private val listening = AtomicBoolean(false)
    private val artGeneration = AtomicLong(0L)
    private var pollJob: Job? = null
    private var lastArtKey: String? = null
    private val artHttpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    }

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
        val artUrl: String?,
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
        synchronized(stateLock) {
            lastArtKey = null
        }
        artGeneration.incrementAndGet()
        _ambientColors.value = null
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

        val result = synchronized(stateLock) {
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
        updateArtworkColors(selected?.artUrl, result)
        return result
    }

    private fun updateArtworkColors(artUrl: String?, track: TrackInfo?) {
        if (track == null || track.title.isBlank()) {
            val changed = synchronized(stateLock) {
                val prev = lastArtKey
                lastArtKey = null
                prev != null
            }
            if (changed) {
                artGeneration.incrementAndGet()
                _ambientColors.value = null
            }
            return
        }
        val cleanUrl = artUrl?.trim().orEmpty()
        val key = "${track.artist}|${track.title}|$cleanUrl"
        val shouldFetch = synchronized(stateLock) {
            if (key == lastArtKey) {
                false
            } else {
                lastArtKey = key
                true
            }
        }
        if (!shouldFetch) return
        val gen = artGeneration.incrementAndGet()
        if (cleanUrl.isEmpty()) {
            _ambientColors.value = null
            return
        }
        scope.launch {
            val extracted = runCatching { extractAmbientColorsFromUrl(cleanUrl) }.getOrNull()
            if (artGeneration.get() == gen && listening.get()) {
                _ambientColors.value = extracted
            }
        }
    }

    private fun extractAmbientColorsFromUrl(url: String): AmbientColors? {
        val rawBytes: ByteArray = when {
            url.startsWith("file://", ignoreCase = true) -> {
                val file = resolveLocalArtFile(url) ?: return null
                if (!file.isFile || file.length() > MAX_ART_BYTES) return null
                file.readBytes()
            }
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> {
                val req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(6))
                    .header("User-Agent", "Auralis/0.1")
                    .GET()
                    .build()
                val resp = artHttpClient.send(req, HttpResponse.BodyHandlers.ofInputStream())
                if (resp.statusCode() !in 200..299) {
                    resp.body().close()
                    return null
                }
                resp.body().use { readBoundedBytes(it, MAX_ART_BYTES) } ?: return null
            }
            else -> {
                val file = File(url)
                if (!file.isFile || file.length() > MAX_ART_BYTES) return null
                file.readBytes()
            }
        }

        val image = runCatching { ByteArrayInputStream(rawBytes).use { ImageIO.read(it) } }.getOrNull()
        if (image != null && image.width > 0 && image.height > 0) {
            val maxDim = 64
            val scale = maxDim.toDouble() / max(image.width, image.height).coerceAtLeast(1)
            val tw = (image.width * scale).toInt().coerceIn(1, maxDim)
            val th = (image.height * scale).toInt().coerceIn(1, maxDim)
            val scaled = BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB)
            val g2 = scaled.createGraphics()
            try {
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g2.drawImage(image, 0, 0, tw, th, null)
            } finally {
                g2.dispose()
            }
            val pixels = scaled.getRGB(0, 0, tw, th, null, 0, tw)
            return AlbumArtColorExtractor.extract(pixels, tw, th)
        }

        // Zero-dep Skia fallback handles WebP and other formats unsupported by Linux ImageIO.
        return extractAmbientColorsWithSkia(rawBytes)
    }

    private fun resolveLocalArtFile(fileUrl: String): File? {
        runCatching { File(URI(fileUrl)) }.getOrNull()?.takeIf { it.isFile }?.let { return it }
        val rawPath = fileUrl.substringAfter("://", missingDelimiterValue = "")
            .substringBefore('#')
            .substringBefore('?')
        if (rawPath.isBlank()) return null
        val decoded = runCatching { URLDecoder.decode(rawPath, Charsets.UTF_8.name()) }.getOrDefault(rawPath)
        return File(decoded).takeIf { it.isFile } ?: File(rawPath).takeIf { it.isFile }
    }

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8_192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun extractAmbientColorsWithSkia(bytes: ByteArray): AmbientColors? {
        val data = runCatching { Data.makeFromBytes(bytes) }.getOrNull() ?: return null
        val codec = runCatching { Codec.makeFromData(data) }.getOrNull()
        if (codec == null) {
            data.close()
            return null
        }
        val bmp = Bitmap()
        return try {
            val w = codec.imageInfo.width
            val h = codec.imageInfo.height
            if (w <= 0 || h <= 0 || w > 8_192 || h > 8_192) return null
            val info = ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
            bmp.allocPixels(info)
            codec.readPixels(bmp, 0)
            val rgba = bmp.readPixels(info, w * 4, 0, 0) ?: return null
            val maxDim = 64
            val stepX = max(1, w / maxDim)
            val stepY = max(1, h / maxDim)
            val outW = (w + stepX - 1) / stepX
            val outH = (h + stepY - 1) / stepY
            val pixels = IntArray(outW * outH)
            var idx = 0
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val off = (y * w + x) * 4
                    val r = rgba[off].toInt() and 0xFF
                    val g = rgba[off + 1].toInt() and 0xFF
                    val b = rgba[off + 2].toInt() and 0xFF
                    val a = rgba[off + 3].toInt() and 0xFF
                    pixels[idx++] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    x += stepX
                }
                y += stepY
            }
            AlbumArtColorExtractor.extract(pixels, outW, outH)
        } catch (_: Throwable) {
            null
        } finally {
            val _b = runCatching { bmp.close() }
            val _c = runCatching { codec.close() }
            val _d = runCatching { data.close() }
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
        val artUrl = extractStringField(metaOut, "mpris:artUrl")

        return QueriedPlayer(
            busName = busName,
            trackId = trackId,
            artUrl = artUrl,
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
        private const val MAX_ART_BYTES = 8 * 1024 * 1024
    }
}
