package com.elotmanik.driverbreak.account.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** The dark and light modules of a QR code, row by row. */
class QrCodeMatrix(val size: Int, private val modules: BooleanArray) {
    fun isDark(x: Int, y: Int): Boolean = modules[y * size + x]

    companion object {
        /** Encodes [content] with medium error correction and a one-module quiet zone. */
        fun encode(content: String): QrCodeMatrix {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
            )
            // Size 0 asks for the smallest matrix, one pixel per module.
            val bits = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
            val size = bits.width
            val modules = BooleanArray(size * size) { bits.get(it % size, it / size) }
            return QrCodeMatrix(size, modules)
        }
    }
}
