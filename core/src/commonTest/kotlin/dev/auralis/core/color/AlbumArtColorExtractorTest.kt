package dev.auralis.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AlbumArtColorExtractorTest {
    @Test
    fun returnsNullForEmptyOrTransparentPixels() {
        assertNull(AlbumArtColorExtractor.extract(IntArray(0)))
        assertNull(AlbumArtColorExtractor.extract(IntArray(16) { 0x00FF0000 }))
    }

    @Test
    fun extractsVibrantPrimaryAndDistinctSecondary() {
        val pixels = IntArray(100) { idx ->
            when {
                idx < 60 -> 0xFF10B981.toInt() // emerald green dominant
                idx < 90 -> 0xFFEF4444.toInt() // red secondary
                else -> 0xFF000000.toInt() // black background ignored
            }
        }
        val colors = assertNotNull(AlbumArtColorExtractor.extract(pixels))
        val pr = (colors.primarySrgb ushr 16) and 0xFF
        val pg = (colors.primarySrgb ushr 8) and 0xFF
        val pb = colors.primarySrgb and 0xFF
        assertTrue(pg > pr && pg > pb, "Expected green-dominant primary, got ($pr, $pg, $pb)")

        val sr = (colors.secondarySrgb ushr 16) and 0xFF
        val sg = (colors.secondarySrgb ushr 8) and 0xFF
        val sb = colors.secondarySrgb and 0xFF
        assertTrue(sr > sg && sr > sb, "Expected red-dominant secondary, got ($sr, $sg, $sb)")

        assertEquals(3, colors.primaryLinear.size)
        assertEquals(3, colors.glowLinear.size)
        assertTrue(colors.primaryLinear.all { it in 0f..1f })
        assertTrue(colors.glowLinear.all { it in 0f..1f })
        assertTrue(colors.primaryLinear[1] > colors.primaryLinear[0])
    }

    @Test
    fun handlesGrayscaleFallbackGracefully() {
        val pixels = IntArray(64) { 0xFF808080.toInt() }
        val colors = assertNotNull(AlbumArtColorExtractor.extract(pixels))
        assertEquals(3, colors.primaryLinear.size)
        assertEquals(3, colors.glowLinear.size)
        assertTrue((colors.primarySrgb ushr 24) == 0xFF)
    }

    @Test
    fun extractsDistinctSpatialEdgeColors() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { idx ->
            val y = idx / w
            if (y < h / 2) 0xFFEF4444.toInt() else 0xFF10B981.toInt()
        }
        val colors = assertNotNull(AlbumArtColorExtractor.extract(pixels, w, h))
        val tr = (colors.topSrgb ushr 16) and 0xFF
        val tg = (colors.topSrgb ushr 8) and 0xFF
        val br = (colors.bottomSrgb ushr 16) and 0xFF
        val bg = (colors.bottomSrgb ushr 8) and 0xFF
        assertTrue(tr > tg, "Expected red-dominant top edge, got ($tr, $tg)")
        assertTrue(bg > br, "Expected green-dominant bottom edge, got ($br, $bg)")
    }

    @Test
    fun detectsGifMagicHeaders() {
        assertTrue(AlbumArtColorExtractor.isGifHeader("GIF89a1234".encodeToByteArray()))
        assertTrue(AlbumArtColorExtractor.isGifHeader("GIF87a".encodeToByteArray()))
        assertFalse(AlbumArtColorExtractor.isGifHeader("PNG".encodeToByteArray()))
        assertFalse(AlbumArtColorExtractor.isGifHeader(byteArrayOf()))
    }
}
