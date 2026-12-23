package dev.auralis.core.color

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Extracted album-art ambient palette shared across Android and Desktop.
 *
 * - [primarySrgb] and [secondarySrgb] are packed `0xAARRGGBB` sRGB colors for Compose UI tinting.
 * - [primaryLinear] and [glowLinear] are linear-space `[r, g, b]` floats matching `NcsParams`.
 */
data class AmbientColors(
    val primarySrgb: Int,
    val secondarySrgb: Int,
    val primaryLinear: List<Float>,
    val glowLinear: List<Float>,
    val topSrgb: Int = primarySrgb,
    val bottomSrgb: Int = secondarySrgb,
    val leftSrgb: Int = primarySrgb,
    val rightSrgb: Int = secondarySrgb,
)

/**
 * Zero-dependency, cross-platform album-art color extractor.
 *
 * Operates on a downsampled ARGB pixel array so Android (`Bitmap`) and Desktop (`ImageIO`)
 * share identical color selection without pulling AndroidX Palette or native image deps.
 */
object AlbumArtColorExtractor {
    private const val HUE_BINS = 24
    private const val MAX_SAMPLES = 4_096

    /** Converts a single sRGB channel (`0..1`) to linear light space (`0..1`). */
    fun srgbToLinear(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    /** Converts a single linear channel (`0..1`) to sRGB (`0..1`). */
    fun linearToSrgb(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
    }

    /**
     * Extracts a vivid primary + complementary secondary palette from ARGB pixels.
     * Returns `null` if the input is empty or completely transparent.
     */
    fun extract(pixels: IntArray): AmbientColors? = extract(pixels, width = 0, height = 0)

    /**
     * Extracts primary/secondary colors plus 4 spatial edge colors ([topSrgb], [bottomSrgb],
     * [leftSrgb], [rightSrgb]) when [width] and [height] are provided.
     */
    fun extract(pixels: IntArray, width: Int, height: Int): AmbientColors? {
        if (pixels.isEmpty()) return null

        val step = max(1, pixels.size / MAX_SAMPLES)
        val binWeight = FloatArray(HUE_BINS)
        val binR = FloatArray(HUE_BINS)
        val binG = FloatArray(HUE_BINS)
        val binB = FloatArray(HUE_BINS)

        var fallbackWeight = 0f
        var fallbackR = 0f
        var fallbackG = 0f
        var fallbackB = 0f
        var validPixels = 0

        val hsv = FloatArray(3)
        var i = 0
        while (i < pixels.size) {
            val argb = pixels[i]
            i += step

            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) continue

            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            validPixels++

            rgbToHsv(r, g, b, hsv)
            val h = hsv[0]
            val s = hsv[1]
            val v = hsv[2]

            // Track a soft luminance-weighted fallback for monochrome/grayscale art.
            val fbW = 0.2f + (1f - abs(v - 0.55f)).coerceAtLeast(0f)
            fallbackWeight += fbW
            fallbackR += r * fbW
            fallbackG += g * fbW
            fallbackB += b * fbW

            // Skip near-black, near-white, and desaturated pixels for vibrant selection.
            if (v < 0.14f || (v > 0.96f && s < 0.14f) || s < 0.16f) continue

            val bin = ((h / 360f) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
            val lumPreference = (1f - abs(v - 0.58f) * 1.15f).coerceIn(0.2f, 1f)
            val weight = (s * s * 1.6f + 0.12f) * lumPreference
            binWeight[bin] += weight
            binR[bin] += r * weight
            binG[bin] += g * weight
            binB[bin] += b * weight
        }

        if (validPixels == 0) return null

        var bestBin = -1
        var bestWeight = 0f
        for (bin in 0 until HUE_BINS) {
            if (binWeight[bin] > bestWeight) {
                bestWeight = binWeight[bin]
                bestBin = bin
            }
        }

        val (primarySrgb, secondarySrgb) = if (bestBin >= 0 && bestWeight > 0.05f) {
            val pr = binR[bestBin] / bestWeight
            val pg = binG[bestBin] / bestWeight
            val pb = binB[bestBin] / bestWeight
            val primary = polishColor(pr, pg, pb, minSat = 0.48f, minVal = 0.68f)

            // Look for a distinct secondary bin at least 3 bins (~45°) away.
            var secondBin = -1
            var secondWeight = 0f
            for (bin in 0 until HUE_BINS) {
                val rawDist = abs(bin - bestBin)
                val circularDist = min(rawDist, HUE_BINS - rawDist)
                if (circularDist >= 3 && binWeight[bin] > secondWeight) {
                    secondWeight = binWeight[bin]
                    secondBin = bin
                }
            }

            val secondary = if (secondBin >= 0 && secondWeight >= bestWeight * 0.18f) {
                polishColor(
                    binR[secondBin] / secondWeight,
                    binG[secondBin] / secondWeight,
                    binB[secondBin] / secondWeight,
                    minSat = 0.42f,
                    minVal = 0.62f,
                )
            } else {
                // Shift hue slightly for a cohesive duotone wash on single-color covers.
                rgbToHsv(pr, pg, pb, hsv)
                hsvToPackedArgb(
                    (hsv[0] + 32f) % 360f,
                    hsv[1].coerceIn(0.45f, 0.88f),
                    hsv[2].coerceIn(0.58f, 0.90f),
                )
            }
            primary to secondary
        } else {
            // Monochrome/grayscale fallback: gentle cool slate tint derived from average luminance.
            val inv = if (fallbackWeight > 0f) 1f / fallbackWeight else 1f
            val avg = ((fallbackR + fallbackG + fallbackB) * inv / 3f).coerceIn(0.28f, 0.82f)
            val p = packArgb(
                (avg * 0.90f).coerceIn(0.25f, 0.92f),
                (avg * 0.96f).coerceIn(0.30f, 0.95f),
                (avg * 1.12f).coerceIn(0.40f, 0.98f),
            )
            val s = packArgb(
                (avg * 0.72f).coerceIn(0.20f, 0.85f),
                (avg * 0.82f).coerceIn(0.25f, 0.88f),
                (avg * 1.05f).coerceIn(0.35f, 0.95f),
            )
            p to s
        }

        val pLin = packedToLinearList(primarySrgb, scale = 1f)
        val gLin = packedToLinearList(secondarySrgb, scale = 0.78f)
        val hasDims = width > 0 && height > 0 && pixels.size >= width * height
        val topSrgb = if (hasDims) extractRegionColor(pixels, width, height, 0, 0, width, (height * 0.42f).toInt().coerceAtLeast(1), primarySrgb) else primarySrgb
        val bottomSrgb = if (hasDims) extractRegionColor(pixels, width, height, 0, (height * 0.58f).toInt().coerceAtMost(height - 1), width, height, secondarySrgb) else secondarySrgb
        val leftSrgb = if (hasDims) extractRegionColor(pixels, width, height, 0, 0, (width * 0.42f).toInt().coerceAtLeast(1), height, primarySrgb) else primarySrgb
        val rightSrgb = if (hasDims) extractRegionColor(pixels, width, height, (width * 0.58f).toInt().coerceAtMost(width - 1), 0, width, height, secondarySrgb) else secondarySrgb
        return AmbientColors(
            primarySrgb = primarySrgb,
            secondarySrgb = secondarySrgb,
            primaryLinear = pLin,
            glowLinear = gLin,
            topSrgb = topSrgb,
            bottomSrgb = bottomSrgb,
            leftSrgb = leftSrgb,
            rightSrgb = rightSrgb,
        )
    }

    private fun extractRegionColor(
        pixels: IntArray,
        width: Int,
        height: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        fallback: Int,
    ): Int {
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        var wSum = 0f
        var fbR = 0f
        var fbG = 0f
        var fbB = 0f
        var fbW = 0f
        val hsv = FloatArray(3)

        val sx0 = x0.coerceIn(0, width)
        val sx1 = x1.coerceIn(sx0, width)
        val sy0 = y0.coerceIn(0, height)
        val sy1 = y1.coerceIn(sy0, height)
        for (y in sy0 until sy1) {
            val row = y * width
            for (x in sx0 until sx1) {
                val argb = pixels[row + x]
                val a = (argb ushr 24) and 0xFF
                if (a < 128) continue
                val r = ((argb ushr 16) and 0xFF) / 255f
                val g = ((argb ushr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f
                rgbToHsv(r, g, b, hsv)
                val s = hsv[1]
                val v = hsv[2]
                val fbw = 0.2f + (1f - abs(v - 0.5f)).coerceAtLeast(0f)
                fbR += r * fbw
                fbG += g * fbw
                fbB += b * fbw
                fbW += fbw
                if (v < 0.12f || s < 0.14f) continue
                val weight = s * s * 1.4f + 0.12f
                rSum += r * weight
                gSum += g * weight
                bSum += b * weight
                wSum += weight
            }
        }
        return when {
            wSum > 0.2f -> polishColor(rSum / wSum, gSum / wSum, bSum / wSum, minSat = 0.40f, minVal = 0.55f)
            fbW > 0.1f -> packArgb(
                (fbR / fbW).coerceIn(0.18f, 0.90f),
                (fbG / fbW).coerceIn(0.18f, 0.90f),
                (fbB / fbW).coerceIn(0.20f, 0.92f),
            )
            else -> fallback
        }
    }

    /** Detects GIF magic bytes (`GIF87a` or `GIF89a`). */
    fun isGifHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 6) return false
        return bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
    }

    private fun polishColor(r: Float, g: Float, b: Float, minSat: Float, minVal: Float): Int {
        val hsv = FloatArray(3)
        rgbToHsv(r, g, b, hsv)
        val sat = hsv[1].coerceIn(minSat, 0.94f)
        val value = hsv[2].coerceIn(minVal, 0.98f)
        return hsvToPackedArgb(hsv[0], sat, value)
    }

    private fun packedToLinearList(argb: Int, scale: Float): List<Float> {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return listOf(
            (srgbToLinear(r) * scale).coerceIn(0f, 1f),
            (srgbToLinear(g) * scale).coerceIn(0f, 1f),
            (srgbToLinear(b) * scale).coerceIn(0f, 1f),
        )
    }

    private fun packArgb(r: Float, g: Float, b: Float): Int {
        val ri = (r.coerceIn(0f, 1f) * 255f).roundToInt()
        val gi = (g.coerceIn(0f, 1f) * 255f).roundToInt()
        val bi = (b.coerceIn(0f, 1f) * 255f).roundToInt()
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    private fun rgbToHsv(r: Float, g: Float, b: Float, out: FloatArray) {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val delta = mx - mn

        val h = when {
            delta <= 0.00001f -> 0f
            mx == r -> 60f * (((g - b) / delta) % 6f)
            mx == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val s = if (mx <= 0.00001f) 0f else delta / mx
        out[0] = h
        out[1] = s
        out[2] = mx
    }

    private fun hsvToPackedArgb(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f
        val c = v * s
        val x = c * (1f - abs(((hh / 60f) % 2f) - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return packArgb(r1 + m, g1 + m, b1 + m)
    }
}
