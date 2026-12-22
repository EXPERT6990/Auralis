package dev.auralis.desktop

import dev.auralis.core.model.OverlayEdges
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.util.Locale

/**
 * Manages the native Linux Wayland (`gtk4-layer-shell`) click-through Fluid Edge overlay.
 *
 * Uses an empty input region and `GTK_LAYER_SHELL_KEYBOARD_MODE_NONE` so clicks and keys
 * pass straight through with zero black background and zero focus stealing.
 */
class DesktopFluidEdgeOverlay {
    private val lock = Any()
    private var process: Process? = null
    private var writer: BufferedWriter? = null

    fun isAvailable(): Boolean = isWaylandSession() && findBinary() != null

    fun isRunning(): Boolean = synchronized(lock) { process?.isAlive == true }

    fun unavailableReason(): String = when {
        !isLinux() -> "True click-through overlay is not yet available on this OS."
        !isWaylandSession() -> "True click-through overlay requires a Wayland session with wlr-layer-shell."
        findBinary() == null -> "Build helper with ./scripts/build-desktop-overlay.sh to enable overlay."
        else -> "Shows transparent click-through Fluid Edge glow on enabled screen edges."
    }

    fun start(
        r: Float,
        g: Float,
        b: Float,
        glow: Float,
        energy: Float,
        isPlaying: Boolean,
        edges: OverlayEdges,
        colorTheme: Int = 0,
    ): Boolean = synchronized(lock) {
        if (process?.isAlive == true) {
            writeStateLocked(r, g, b, glow, energy, isPlaying, edges, colorTheme)
            return true
        }
        val bin = findBinary() ?: return false
        return runCatching {
            val pb = ProcessBuilder(bin.absolutePath)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
            // Force native Wayland + Cairo renderer so AWT/XWayland env vars (e.g. GDK_BACKEND=x11)
            // never break gtk4-layer-shell and GTK4 avoids Vulkan 1x1 layer-shell surface hangs.
            pb.environment()["GDK_BACKEND"] = "wayland"
            pb.environment()["GSK_RENDERER"] = "cairo"
            val proc = pb.start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            writeStateLocked(r, g, b, glow, energy, isPlaying, edges, colorTheme)
            val exitedEarly = proc.waitFor(150L, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (exitedEarly) {
                stopLocked()
                false
            } else {
                true
            }
        }.onFailure {
            stopLocked()
        }.getOrDefault(false)
    }

    fun updateState(
        r: Float,
        g: Float,
        b: Float,
        glow: Float,
        energy: Float,
        isPlaying: Boolean,
        edges: OverlayEdges,
        colorTheme: Int = 0,
    ) {
        synchronized(lock) {
            if (process?.isAlive != true) return
            writeStateLocked(r, g, b, glow, energy, isPlaying, edges, colorTheme)
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun writeStateLocked(
        r: Float,
        g: Float,
        b: Float,
        glow: Float,
        energy: Float,
        isPlaying: Boolean,
        edges: OverlayEdges,
        colorTheme: Int,
    ) {
        val out = writer ?: return
        val line = String.format(
            Locale.US,
            "state %.4f %.4f %.4f %.4f %.4f %d %d %d %d %d %d\n",
            r.coerceIn(0f, 1f),
            g.coerceIn(0f, 1f),
            b.coerceIn(0f, 1f),
            glow.coerceIn(0.1f, 2.5f),
            energy.coerceIn(0f, 1f),
            if (isPlaying) 1 else 0,
            if (edges.top) 1 else 0,
            if (edges.bottom) 1 else 0,
            if (edges.left) 1 else 0,
            if (edges.right) 1 else 0,
            if (colorTheme == 1) 1 else 0,
        )
        runCatching {
            out.write(line)
            out.flush()
        }.onFailure {
            stopLocked()
        }
    }

    private fun stopLocked() {
        val _q = runCatching {
            writer?.write("quit\n")
            writer?.flush()
        }
        val _c = runCatching { writer?.close() }
        writer = null
        val proc = process
        process = null
        if (proc != null && proc.isAlive) {
            proc.destroy()
        }
    }

    companion object {
        private fun isLinux(): Boolean =
            System.getProperty("os.name").orEmpty().lowercase().contains("linux")

        private fun isWaylandSession(): Boolean {
            if (!isLinux()) return false
            val session = System.getenv("XDG_SESSION_TYPE").orEmpty().lowercase()
            val waylandDisplay = System.getenv("WAYLAND_DISPLAY").orEmpty()
            return session == "wayland" || waylandDisplay.isNotBlank()
        }

        private fun findBinary(): File? {
            val home = System.getProperty("user.home").orEmpty()
            val candidates = listOf(
                File("desktopApp/native/auralis-overlay"),
                File("../desktopApp/native/auralis-overlay"),
                File(home, ".local/share/auralis/auralis-overlay"),
            )
            return candidates.firstOrNull { it.isFile && it.canExecute() }
        }
    }
}
