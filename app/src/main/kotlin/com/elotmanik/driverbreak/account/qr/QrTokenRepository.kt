package com.elotmanik.driverbreak.account.qr

import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.firebaseCall
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

interface QrTokenRepository {
    /**
     * Asks the issueQrToken Cloud Function for a new token. The previous token,
     * if any, stops working. The app never generates or writes the token itself.
     */
    suspend fun issueQrToken(): Outcome<String>
}

class FunctionsQrTokenRepository(
    private val functions: FirebaseFunctions,
) : QrTokenRepository {

    override suspend fun issueQrToken(): Outcome<String> {
        val result = firebaseCall {
            functions.getHttpsCallable(ISSUE_QR_TOKEN).call().await().getData()
        }
        return when (result) {
            is Outcome.Failure -> result
            is Outcome.Success -> {
                val token = (result.value as? Map<*, *>)?.get(QR_TOKEN_KEY) as? String
                if (token.isNullOrEmpty()) Outcome.Failure(AppError.UNKNOWN) else Outcome.Success(token)
            }
        }
    }

    private companion object {
        const val ISSUE_QR_TOKEN = "issueQrToken"
        const val QR_TOKEN_KEY = "qrToken"
    }
}
