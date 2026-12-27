package org.crazyromteam.maetplayer

/** Keys only the first tile, before filtering can spread a black matte into the edges. */
internal object ThumbnailTransparency {
    private const val BLACK = -0x1000000
    private const val MATTE_LIMIT = 24

    fun apply(pixels: IntArray, width: Int) {
        val lastRow = pixels.size - width
        // SPI compression can leave small RGB errors in a solid black background.
        // Only expand the key from opaque black on the perimeter. Transparent space
        // and interior black details must not seed removal of other dark colors.
        var queue: IntArray? = null
        var head = 0
        var tail = 0
        fun enqueue(index: Int) {
            val pixel = pixels[index]
            if (pixel ushr 24 != 255 || (pixel shr 16 and 255) > MATTE_LIMIT ||
                (pixel shr 8 and 255) > MATTE_LIMIT || (pixel and 255) > MATTE_LIMIT) return
            pixels[index] = 0
            val pending = queue ?: IntArray(pixels.size).also { queue = it }
            pending[tail++] = index
        }
        fun seed(index: Int) {
            if (pixels[index] == BLACK) enqueue(index)
        }
        for (x in 0 until width) {
            seed(x)
            seed(lastRow + x)
        }
        for (start in width until lastRow step width) {
            seed(start)
            seed(start + width - 1)
        }
        val pending = queue
        if (pending == null) {
            // Without a black border, retain the original exact-black key for
            // artwork on an already transparent canvas.
            for (i in pixels.indices) {
                if (pixels[i] and 0xffffff == 0) pixels[i] = 0
            }
            return
        }
        // With a matte, enclosed black pixels (such as warning glyphs) are artwork.
        while (head < tail) {
            val i = pending[head++]
            val x = i % width
            if (x > 0) enqueue(i - 1)
            if (x < width - 1) enqueue(i + 1)
            if (i >= width) enqueue(i - width)
            if (i < lastRow) enqueue(i + width)
        }
    }
}
