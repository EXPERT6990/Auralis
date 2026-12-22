package dev.auralis.desktop

import androidx.compose.ui.graphics.toPixelMap
import dev.auralis.core.color.AlbumArtColorExtractor
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.ImageInfo
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode
import javax.imageio.stream.MemoryCacheImageOutputStream
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopBackgroundMediaTest {
    private fun buildTwoFrameGifBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("gif").next()
        try {
            MemoryCacheImageOutputStream(baos).use { ios ->
                writer.output = ios
                writer.prepareWriteSequence(null)

                val colors = intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt())
                for (color in colors) {
                    val img = BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB)
                    for (y in 0 until 4) {
                        for (x in 0 until 4) {
                            img.setRGB(x, y, color)
                        }
                    }
                    val param = writer.defaultWriteParam
                    val meta = writer.getDefaultImageMetadata(
                        javax.imageio.ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_INT_ARGB),
                        param,
                    )
                    val formatName = meta.nativeMetadataFormatName
                    val root = meta.getAsTree(formatName) as IIOMetadataNode
                    val gce = IIOMetadataNode("GraphicControlExtension").apply {
                        setAttribute("disposalMethod", "none")
                        setAttribute("userInputFlag", "FALSE")
                        setAttribute("transparentColorFlag", "FALSE")
                        setAttribute("delayTime", "10") // 100ms
                        setAttribute("transparentColorIndex", "0")
                    }
                    root.appendChild(gce)
                    meta.setFromTree(formatName, root)
                    writer.writeToSequence(IIOImage(img, null, meta), param)
                }
                writer.endWriteSequence()
            }
        } finally {
            writer.dispose()
        }
        return baos.toByteArray()
    }

    @Test
    fun decodesAnimatedGifAndSnapshotsAreImmutable() {
        val gifBytes = buildTwoFrameGifBytes()
        assertTrue(AlbumArtColorExtractor.isGifHeader(gifBytes))

        val data = Data.makeFromBytes(gifBytes)
        val codec = Codec.makeFromData(data)
        val info = ImageInfo(
            width = codec.imageInfo.width,
            height = codec.imageInfo.height,
            colorType = ColorType.N32,
            alphaType = ColorAlphaType.PREMUL,
        )
        val scratch = Bitmap()
        try {
            assertEquals(2, codec.frameCount)
            assertEquals(4, info.width)
            assertEquals(4, info.height)
            scratch.allocPixels(info)

            codec.readPixels(scratch, 0)
            val frame0 = assertNotNull(snapshotImmutableBitmap(scratch, info))
            val frame0PixelBefore = frame0.toPixelMap()[0, 0]

            // Overwrite scratch buffer with frame 1 and verify frame 0 snapshot did NOT mutate.
            val req = codec.framesInfo.getOrNull(1)?.requiredFrame ?: -1
            val usePrior = if (req == 0) 0 else -1
            codec.readPixels(scratch, 1, usePrior)
            val frame1 = assertNotNull(snapshotImmutableBitmap(scratch, info))
            val frame0PixelAfter = frame0.toPixelMap()[0, 0]
            val frame1Pixel = frame1.toPixelMap()[0, 0]

            assertEquals(frame0PixelBefore, frame0PixelAfter, "Frame 0 snapshot must not alias scratch buffer")
            assertNotEquals(frame0PixelAfter, frame1Pixel, "Frame 1 should differ from frame 0")
            assertTrue(frame0PixelAfter.red > 0.9f && frame0PixelAfter.blue < 0.1f)
            assertTrue(frame1Pixel.blue > 0.9f && frame1Pixel.red < 0.1f)
        } finally {
            scratch.close()
            codec.close()
            data.close()
        }
    }
}
