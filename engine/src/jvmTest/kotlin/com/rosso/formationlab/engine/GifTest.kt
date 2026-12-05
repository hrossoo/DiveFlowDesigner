package com.rosso.formationlab.engine

import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Checks our GIF writer against the JDK's own GIF reader. */
class GifTest {
    private fun close(a: Int, b: Int) = (0..2).all { abs(((a shr (it * 8)) and 255) - ((b shr (it * 8)) and 255)) <= 8 }

    @Test
    fun aStandardReaderSeesTheSameFramesAndTiming() {
        val w = 97; val h = 61
        // Frame 0: four flat quadrants. Frame 1: noisy stripes, which stress the compressor (it must reset its table).
        val colours = intArrayOf(0xFFE53935.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt(), 0xFFFFFFFF.toInt())
        val f0 = IntArray(w * h) { i -> colours[(if (i % w < w / 2) 0 else 1) + (if (i / w < h / 2) 0 else 2)] }
        var seed = 12345
        val f1 = IntArray(w * h) { seed = seed * 1103515245 + 12345; colours[(seed ushr 16) and 3] }
        val big = IntArray(400 * 300) { i -> seed = seed * 1103515245 + 12345; colours[(seed ushr 16) and 3] }

        val gif = Gif.encode(w, h, listOf(Gif.Frame(f0, 100), Gif.Frame(f1, 7)))
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(gif))
        assertEquals(2, reader.getNumImages(true))
        for ((n, frame) in listOf(f0, f1).withIndex()) {
            val img = reader.read(n)
            assertEquals(w, img.width); assertEquals(h, img.height)
            for (y in 0 until h) for (x in 0 until w) assertTrue(close(frame[y * w + x], img.getRGB(x, y)), "frame $n pixel $x,$y")
        }
        val delay = reader.getImageMetadata(1).getAsTree("javax_imageio_gif_image_1.0").childNodes.let { nodes ->
            (0 until nodes.length).map { nodes.item(it) }.first { it.nodeName == "GraphicControlExtension" }.attributes.getNamedItem("delayTime").nodeValue
        }
        assertEquals("7", delay)

        // A frame large and noisy enough to fill the 4096-entry table several times over.
        val one = ImageIO.read(ByteArrayInputStream(Gif.encode(400, 300, listOf(Gif.Frame(big, 10)))))
        for (i in big.indices step 37) assertTrue(close(big[i], one.getRGB(i % 400, i / 400)), "big frame pixel $i")
    }
}
