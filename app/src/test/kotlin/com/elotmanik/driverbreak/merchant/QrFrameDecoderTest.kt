package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.account.qr.QrCodeMatrix
import com.elotmanik.driverbreak.merchant.scan.QrFrameDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrFrameDecoderTest {

    @Test
    fun decodesTheSameTokenTheDriverQrEncodes() {
        val token = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ"
        val matrix = QrCodeMatrix.encode(token)
        val (luminance, size) = luminance(matrix)

        assertEquals(token, QrFrameDecoder.decodePackedLuminance(luminance, size, size))
        assertEquals(token, QrFrameDecoder.decodePixels(pixels(matrix), size, size))
        assertEquals(token, QrFrameDecoder.decodeYPlane(withRowPadding(luminance, size), size, size, size + 2, 1))
    }

    @Test
    fun returnsNullWhenTheFrameHasNoCode() {
        val blank = ByteArray(32 * 32) { 0xFF.toByte() }

        assertNull(QrFrameDecoder.decodePackedLuminance(blank, 32, 32))
        assertNull(QrFrameDecoder.decodePackedLuminance(byteArrayOf(1, 2, 3), 2, 2))
        assertNull(QrFrameDecoder.decodeYPlane(byteArrayOf(1, 2), 4, 4, 4, 1))
    }

    private fun luminance(matrix: QrCodeMatrix): Pair<ByteArray, Int> {
        val size = matrix.size * SCALE
        val bytes = ByteArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                bytes[y * size + x] = if (matrix.isDark(x / SCALE, y / SCALE)) 0 else 0xFF.toByte()
            }
        }
        return bytes to size
    }

    private fun pixels(matrix: QrCodeMatrix): IntArray {
        val size = matrix.size * SCALE
        return IntArray(size * size) { index ->
            val x = (index % size) / SCALE
            val y = (index / size) / SCALE
            if (matrix.isDark(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }

    /** Two unused bytes at the end of each row, as a camera Y plane can. */
    private fun withRowPadding(packed: ByteArray, width: Int): ByteArray {
        val height = packed.size / width
        val stride = width + 2
        val raw = ByteArray(stride * height)
        for (y in 0 until height) {
            packed.copyInto(raw, y * stride, y * width, (y + 1) * width)
        }
        return raw
    }

    private companion object {
        const val SCALE = 8
    }
}
