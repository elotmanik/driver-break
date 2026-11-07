package com.elotmanik.driverbreak.account

import com.elotmanik.driverbreak.account.qr.QrCodeMatrix
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test

class QrCodeMatrixTest {

    @Test
    fun encodedTokenDecodesBackToTheSameToken() {
        val token = "Q2xhdWRlLWRyaXZlci1icmVhay10b2tlbi0xMjM0NTY"
        val matrix = QrCodeMatrix.encode(token)

        assertEquals(token, decode(matrix))
    }

    /** Renders the matrix at 8 pixels per module and decodes it with ZXing. */
    private fun decode(matrix: QrCodeMatrix): String {
        val scale = 8
        val width = matrix.size * scale
        val pixels = IntArray(width * width) { index ->
            val x = (index % width) / scale
            val y = (index / width) / scale
            if (matrix.isDark(x, y)) BLACK else WHITE
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, width, pixels)))
        return QRCodeReader().decode(bitmap).text
    }

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
