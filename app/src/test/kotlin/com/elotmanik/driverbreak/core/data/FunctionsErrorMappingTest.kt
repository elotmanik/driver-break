package com.elotmanik.driverbreak.core.data

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.messageRes
import com.google.firebase.functions.FirebaseFunctionsException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Constructor

/**
 * scanDriverQr returns not-found, invalid-argument and failed-precondition on purpose,
 * and issueQrToken returns resource-exhausted. Those codes need their own message. Anything still unknown keeps the generic message,
 * which is the only case that logs stack frames.
 */
class FunctionsErrorMappingTest {

    @Test
    fun notFoundMapsToAnUnknownOrRegeneratedCode() {
        assertEquals(AppError.QR_NOT_FOUND, functionsError(FirebaseFunctionsException.Code.NOT_FOUND).toAppError())
        assertEquals(R.string.error_qr_not_found, AppError.QR_NOT_FOUND.messageRes())
    }

    @Test
    fun invalidArgumentMapsToACodeThatIsNotDriverBreak() {
        assertEquals(AppError.QR_INVALID, functionsError(FirebaseFunctionsException.Code.INVALID_ARGUMENT).toAppError())
        assertEquals(R.string.error_qr_invalid, AppError.QR_INVALID.messageRes())
    }

    @Test
    fun failedPreconditionMapsToARestaurantThatIsNotValidated() {
        assertEquals(
            AppError.RESTAURANT_NOT_VALIDATED,
            functionsError(FirebaseFunctionsException.Code.FAILED_PRECONDITION).toAppError(),
        )
        assertEquals(R.string.error_restaurant_not_validated, AppError.RESTAURANT_NOT_VALIDATED.messageRes())
    }

    @Test
    fun resourceExhaustedMapsToATokenIssuedTooSoon() {
        assertEquals(AppError.TOO_SOON, functionsError(FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED).toAppError())
        assertEquals(R.string.error_too_soon, AppError.TOO_SOON.messageRes())
    }

    @Test
    fun unexpectedFunctionsCodesStayUnknownSoTheirStackIsLogged() {
        assertEquals(AppError.UNKNOWN, functionsError(FirebaseFunctionsException.Code.INTERNAL).toAppError())
        assertEquals(AppError.UNKNOWN, functionsError(FirebaseFunctionsException.Code.UNKNOWN).toAppError())
        assertEquals(R.string.error_unknown, AppError.UNKNOWN.messageRes())
    }

    @Test
    fun unavailableStillMapsToNetwork() {
        assertEquals(AppError.NETWORK, functionsError(FirebaseFunctionsException.Code.UNAVAILABLE).toAppError())
    }

    private fun functionsError(code: FirebaseFunctionsException.Code): FirebaseFunctionsException {
        // Kotlin marks this constructor internal, so app code cannot call it.
        // Reflection uses the JVM constructor. An SDK upgrade that changes that
        // signature will break this helper.
        val constructor: Constructor<*> = FirebaseFunctionsException::class.java.getDeclaredConstructor(
            String::class.java,
            FirebaseFunctionsException.Code::class.java,
            Any::class.java,
        )
        constructor.isAccessible = true
        return constructor.newInstance("server detail", code, null) as FirebaseFunctionsException
    }
}
