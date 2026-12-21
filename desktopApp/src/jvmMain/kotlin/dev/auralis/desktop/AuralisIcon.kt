package dev.auralis.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage

/**
 * Generates the Auralis window icon matching the adaptive icon copied from LyricsPulse.
 */
fun createAuralisWindowIcon(size: Int = 256): BitmapPainter {
    val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = img.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val scale = size / 108f

        // Radial dark background (#101C33 -> #070A12)
        g.paint = RadialGradientPaint(
            Point2D.Float(54f * scale, 54f * scale),
            72f * scale,
            floatArrayOf(0f, 1f),
            arrayOf(Color(0x10, 0x1C, 0x33), Color(0x07, 0x0A, 0x12)),
        )
        g.fillRect(0, 0, size, size)

        // Outer NCS halo ring (#38BDF8)
        g.color = Color(0x38, 0xBD, 0xF8)
        g.stroke = BasicStroke(3.2f * scale)
        g.draw(Ellipse2D.Float(28f * scale, 28f * scale, 52f * scale, 52f * scale))

        // Inner subtle glow ring (#667DD3FC)
        g.color = Color(0x7D, 0xD3, 0xFC, 0x66)
        g.stroke = BasicStroke(1.4f * scale)
        g.draw(Ellipse2D.Float(34f * scale, 34f * scale, 40f * scale, 40f * scale))

        // Symmetric equalizer & lyric cadence bars
        val bars = listOf(
            Triple(42f, 49f, 10f) to Color(0xFF, 0xFF, 0xFF),
            Triple(47.5f, 43f, 22f) to Color(0x38, 0xBD, 0xF8),
            Triple(52.75f, 39f, 30f) to Color(0xFF, 0xFF, 0xFF),
            Triple(58f, 44f, 20f) to Color(0xFB, 0xBC, 0x05),
            Triple(63.5f, 49f, 10f) to Color(0x34, 0xA8, 0x53),
        )
        for ((geom, col) in bars) {
            val (x, y, h) = geom
            g.color = col
            g.fill(Rectangle2D.Float(x * scale, y * scale, 2.5f * scale, h * scale))
        }
    } finally {
        g.dispose()
    }
    return BitmapPainter(img.toComposeImageBitmap())
}
