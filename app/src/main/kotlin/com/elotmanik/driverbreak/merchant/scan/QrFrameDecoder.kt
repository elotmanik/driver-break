package com.elotmanik.driverbreak.merchant.scan

import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Reads the text of one QR code from camera bytes. Returns null when the frame
 * has no readable code. The text is not logged.
 */
object QrFrameDecoder {

    /** [luminance] is packed row by row, one byte per pixel, 0 dark and 255 light. */
    fun decodePackedLuminance(luminance: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || luminance.size != width * height) return null
        return decode(
            PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false),
        )
    }

    /**
     * [raw] is the camera's Y plane, which can have a row stride wider than the
     * image and a pixel stride greater than one.
     */
    fun decodeYPlane(
        raw: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
    ): String? {
        val packed = packY(raw, width, height, rowStride, pixelStride) ?: return null
        return decodePackedLuminance(packed, width, height)
    }

    /** [pixels] is packed row by row, one ARGB int per pixel. */
    fun decodePixels(pixels: IntArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || pixels.size != width * height) return null
        return decode(RGBLuminanceSource(width, height, pixels))
    }

    private fun packY(
        raw: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
    ): ByteArray? {
        if (width <= 0 || height <= 0 || pixelStride <= 0 || rowStride < (width - 1) * pixelStride + 1) {
            return null
        }
        val needed = (height - 1) * rowStride + (width - 1) * pixelStride + 1
        if (raw.size < needed) return null
        val packed = ByteArray(width * height)
        var index = 0
        for (y in 0 until height) {
            val row = y * rowStride
            for (x in 0 until width) {
                packed[index] = raw[row + x * pixelStride]
                index++
            }
        }
        return packed
    }

    private fun decode(source: LuminanceSource): String? =
        try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
        } catch (e: ReaderException) {
            null
        }
}
