package com.elotmanik.driverbreak.merchant.scan

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Delivers a QR payload as if the camera had read it. Only the debug build has
 * this, so instrumented tests can record a visit on an emulator that has no
 * code in front of the lens. The release build accepts nothing here.
 */
object ScanCodeInjector {
    private val pending = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val codes: Flow<String> = pending

    /**
     * False when the scan screen is not listening yet. Callers retry until it is.
     * [MutableSharedFlow.tryEmit] returns true and drops the value when nobody
     * is collecting, so the subscription check is what makes a retry work.
     */
    fun submit(raw: String): Boolean =
        pending.subscriptionCount.value > 0 && pending.tryEmit(raw)
}
