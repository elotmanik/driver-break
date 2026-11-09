package com.elotmanik.driverbreak.merchant.scan

import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.firebaseCall
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/** Sends a scanned driver token to the scanDriverQr Cloud Function. */
interface VisitScanRepository {
    /** Returns the new visit id when the function recorded the visit. */
    suspend fun scan(qrToken: String, restaurantId: String): Outcome<String>
}

class FunctionsVisitScanRepository(
    private val functions: FirebaseFunctions,
) : VisitScanRepository {

    override suspend fun scan(qrToken: String, restaurantId: String): Outcome<String> {
        val result = firebaseCall {
            functions.getHttpsCallable(SCAN_DRIVER_QR)
                .call(mapOf(QR_TOKEN_KEY to qrToken, RESTAURANT_ID_KEY to restaurantId))
                .await()
                .getData()
        }
        return when (result) {
            is Outcome.Failure -> result
            is Outcome.Success -> {
                val visitId = (result.value as? Map<*, *>)?.get(VISIT_ID_KEY) as? String
                if (visitId.isNullOrEmpty()) Outcome.Failure(AppError.UNKNOWN) else Outcome.Success(visitId)
            }
        }
    }

    private companion object {
        const val SCAN_DRIVER_QR = "scanDriverQr"
        const val QR_TOKEN_KEY = "qrToken"
        const val RESTAURANT_ID_KEY = "restaurantId"
        const val VISIT_ID_KEY = "visitId"
    }
}
