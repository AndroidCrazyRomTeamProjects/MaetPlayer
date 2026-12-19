package org.crazyromteam.maetplayer

import android.graphics.Bitmap
import android.view.Surface

class MaetDecoder {
    external fun decodeSpi(spiPath: String, outPath: String): String
    external fun previewSpi(spiPath: String, surface: Surface): Boolean
    external fun getSpiDimensions(spiPath: String): IntArray? // Returns [width, height]
    external fun getSpiInfo(spiPath: String): String?

    external fun decodeSpiToBitmap(spiPath: String): Bitmap?
    external fun decodeSpiBytesToBitmap(spiBytes: ByteArray): Bitmap?
    external fun decodeSpiFrames(spiPath: String): Array<Bitmap>?
    external fun decodeSpiBytesFrames(spiBytes: ByteArray): Array<Bitmap>?

    external fun encodeBitmapToSpiBytes(
        bitmap: Bitmap,
        qp: Int = 0,
        shortSqh: Boolean = true,
        useSbac: Boolean = true,
        complexity: Int = 3
    ): ByteArray?

    external fun encodeBitmapToSpi(
        bitmap: Bitmap,
        outPath: String,
        qp: Int = 0,
        shortSqh: Boolean = true,
        useSbac: Boolean = true,
        complexity: Int = 3
    ): String

    companion object {
        init {
            System.loadLibrary("maet_jni")
        }
    }
}
