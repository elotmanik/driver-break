package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.merchant.scan.ScanCodeInjector
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScanCodeInjectorTest {

    @Test
    fun submitIsFalseUntilTheScanScreenIsListening() = runTest {
        assertFalse(ScanCodeInjector.submit("too-early"))
        val received = mutableListOf<String>()
        val job = launch {
            ScanCodeInjector.codes.collect { received += it }
        }
        advanceUntilIdle()

        assertTrue(ScanCodeInjector.submit("from-the-camera"))
        advanceUntilIdle()

        assertEquals(listOf("from-the-camera"), received)
        job.cancel()
    }
}
