package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.merchant.scan.QrPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrPayloadTest {

    @Test
    fun acceptsTheTokenShapeTheFunctionIssues() {
        val token = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ"

        assertEquals(43, token.length)
        assertEquals(token, QrPayload.tokenOrNull("  $token\n"))
    }

    @Test
    fun rejectsAnythingThatIsNotTheToken() {
        assertNull(QrPayload.tokenOrNull("driver-1"))
        assertNull(QrPayload.tokenOrNull("driver@example.com"))
        assertNull(QrPayload.tokenOrNull("https://driverbreak.example/qr"))
        assertNull(QrPayload.tokenOrNull(""))
        assertNull(QrPayload.tokenOrNull("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOP"))
    }
}
