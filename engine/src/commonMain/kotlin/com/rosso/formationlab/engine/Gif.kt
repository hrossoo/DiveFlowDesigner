package com.rosso.formationlab.engine

/** Writes animated GIFs. Pure Kotlin, so it works the same on Android and in the browser. */
object Gif {
    /** One picture of the animation: pixels as 0xAARRGGBB row by row, shown for [delayCs] hundredths of a second. */
    class Frame(val argb: IntArray, val delayCs: Int)

    private class Bytes {
        var data = ByteArray(1 shl 16)
        var size = 0
        fun put(b: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = b.toByte()
        }
        fun short(v: Int) { put(v and 0xFF); put((v shr 8) and 0xFF) }
        fun text(s: String) = s.forEach { put(it.code) }
    }

    private fun key15(c: Int) = ((c shr 9) and 0x7C00) or ((c shr 6) and 0x3E0) or ((c shr 3) and 0x1F)

    /** An animation that loops forever. All frames share one palette of the 256 most used colours. */
    fun encode(width: Int, height: Int, frames: List<Frame>): ByteArray {
        require(frames.isNotEmpty() && frames.all { it.argb.size == width * height }) { "every frame must be width x height" }

        // Palette: the most common colours (at 5 bits per channel) across the whole animation.
        val counts = IntArray(32768)
        for (f in frames) for (c in f.argb) counts[key15(c)]++
        val used = (0 until 32768).filter { counts[it] > 0 }
        val palette = used.sortedByDescending { counts[it] }.take(256)
        fun r(k: Int) = (k shr 10) and 31
        fun g(k: Int) = (k shr 5) and 31
        fun b(k: Int) = k and 31
        val nearest = IntArray(32768) { -1 }
        palette.forEachIndexed { i, k -> nearest[k] = i }
        for (k in used) if (nearest[k] < 0) {
            var best = 0
            var bestD = Int.MAX_VALUE
            palette.forEachIndexed { i, p ->
                val dr = r(k) - r(p); val dg = g(k) - g(p); val db = b(k) - b(p)
                val d = dr * dr + dg * dg + db * db
                if (d < bestD) { bestD = d; best = i }
            }
            nearest[k] = best
        }

        val out = Bytes()
        out.text("GIF89a")
        out.short(width); out.short(height)
        out.put(0xF7); out.put(0); out.put(0) // global palette of 256 colours
        for (i in 0 until 256) {
            val k = palette.getOrElse(i) { 0 }
            out.put(r(k) * 255 / 31); out.put(g(k) * 255 / 31); out.put(b(k) * 255 / 31)
        }
        out.put(0x21); out.put(0xFF); out.put(11); out.text("NETSCAPE2.0"); out.put(3); out.put(1); out.short(0); out.put(0) // loop forever

        for (f in frames) {
            out.put(0x21); out.put(0xF9); out.put(4); out.put(0); out.short(f.delayCs); out.put(0); out.put(0)
            out.put(0x2C); out.short(0); out.short(0); out.short(width); out.short(height); out.put(0)
            lzw(f.argb, nearest, out)
        }
        out.put(0x3B)
        return out.data.copyOf(out.size)
    }

    /** GIF's LZW compression of one frame, written as length-prefixed blocks. */
    private fun lzw(argb: IntArray, nearest: IntArray, out: Bytes) {
        val clear = 256
        val end = 257
        out.put(8)
        val block = ByteArray(255)
        var blockSize = 0
        var bits = 0
        var bitCount = 0
        var codeSize = 9
        fun emit(code: Int) {
            bits = bits or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                block[blockSize++] = bits.toByte()
                bits = bits ushr 8
                bitCount -= 8
                if (blockSize == 255) { out.put(255); for (x in block) out.put(x.toInt()); blockSize = 0 }
            }
        }

        val table = HashMap<Int, Int>()
        var next = 258
        emit(clear)
        var prefix = nearest[key15(argb[0])]
        for (i in 1 until argb.size) {
            val c = nearest[key15(argb[i])]
            val key = (prefix shl 8) or c
            val code = table[key]
            if (code != null) { prefix = code; continue }
            emit(prefix)
            if (next < 4096) {
                table[key] = next++
                if (next > (1 shl codeSize) && codeSize < 12) codeSize++
            } else {
                emit(clear)
                table.clear(); next = 258; codeSize = 9
            }
            prefix = c
        }
        emit(prefix)
        emit(end)
        if (bitCount > 0) block[blockSize++] = bits.toByte()
        if (blockSize > 0) { out.put(blockSize); for (x in 0 until blockSize) out.put(block[x].toInt()) }
        out.put(0)
    }
}
