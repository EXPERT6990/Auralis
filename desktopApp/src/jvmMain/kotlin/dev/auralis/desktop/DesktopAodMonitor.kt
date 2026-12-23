package dev.auralis.desktop

import java.awt.MouseInfo
import java.awt.Point
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Monitors desktop screen-lock / screensaver state (Linux D-Bus `org.freedesktop.ScreenSaver`)
 * and global pointer activity (`MouseInfo`) so Auralis can enter/exit fullscreen AOD and
 * automatically re-enter after idle timeout.
 */
class DesktopAodMonitor {
    private val isLinux = System.getProperty("os.name").orEmpty().lowercase().contains("linux")
    private var lastPointer: Point? = null
    private var lastLockActive: Boolean = false

    fun readPointerLocation(): Point? = runCatching {
        MouseInfo.getPointerInfo()?.location
    }.getOrNull()

    /**
     * Returns `true` if the cursor moved more than [thresholdPx] since the last poll.
     */
    fun pollPointerMoved(thresholdPx: Int = 6): Boolean {
        val current = readPointerLocation() ?: return false
        val previous = lastPointer
        lastPointer = current
        if (previous == null) return false
        return abs(current.x - previous.x) > thresholdPx || abs(current.y - previous.y) > thresholdPx
    }

    /**
     * Resets the baseline pointer position (call right when entering AOD to ignore jitter).
     */
    fun resetPointerBaseline() {
        lastPointer = readPointerLocation()
    }

    /**
     * Checks whether the Linux screensaver / screen lock just transitioned from inactive -> active.
     */
    fun pollScreenLockTriggered(): Boolean {
        if (!isLinux) return false
        val active = queryLinuxScreenSaverActive()
        val triggered = active && !lastLockActive
        lastLockActive = active
        return triggered
    }

    private fun queryLinuxScreenSaverActive(): Boolean {
        return runCatching {
            val proc = ProcessBuilder(
                "gdbus", "call", "--session",
                "--dest", "org.freedesktop.ScreenSaver",
                "--object-path", "/ScreenSaver",
                "--method", "org.freedesktop.ScreenSaver.GetActive",
            ).redirectErrorStream(true).start()
            val finished = proc.waitFor(400L, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return false
            }
            val out = proc.inputStream.bufferedReader().readText()
            out.contains("(true,)") || out.contains("boolean true")
        }.getOrDefault(false)
    }
}
