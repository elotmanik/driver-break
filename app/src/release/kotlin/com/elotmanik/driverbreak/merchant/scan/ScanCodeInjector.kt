package com.elotmanik.driverbreak.merchant.scan

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Release builds have no test injector. The camera is the only way in. */
object ScanCodeInjector {
    val codes: Flow<String> = emptyFlow()

    @Suppress("UNUSED_PARAMETER")
    fun submit(raw: String): Boolean = false
}
