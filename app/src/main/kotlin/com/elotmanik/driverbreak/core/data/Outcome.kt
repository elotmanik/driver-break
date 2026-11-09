package com.elotmanik.driverbreak.core.data

import android.util.Log
import com.elotmanik.driverbreak.BuildConfig
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException

/** Expected failures, returned as values instead of exceptions (see CODING_RULES.md). */
enum class AppError {
    INVALID_CREDENTIALS,
    EMAIL_ALREADY_USED,
    WEAK_PASSWORD,
    INVALID_EMAIL,
    GOOGLE_SIGN_IN_UNAVAILABLE,
    CANCELLED,
    NETWORK,
    PERMISSION_DENIED,
    INVALID_PROFILE,
    QR_NOT_FOUND,
    QR_INVALID,
    RESTAURANT_NOT_VALIDATED,
    /** The server refused because the same action was done too recently. */
    TOO_SOON,
    /** The offer line is longer than the restaurant rules allow. */
    OFFER_TEXT_TOO_LONG,
    UNKNOWN,
}

/** The result of a repository call. */
sealed interface Outcome<out T> {
    data class Success<T>(val value: T) : Outcome<T>
    data class Failure(val error: AppError) : Outcome<Nothing>
}

/**
 * Runs a Firebase call and turns its expected exceptions into [Outcome.Failure].
 * Rethrows [CancellationException] so coroutine cancellation still works.
 */
suspend fun <T> firebaseCall(block: suspend () -> T): Outcome<T> =
    try {
        Outcome.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val error = e.toAppError()
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "Firebase call failed: ${e.describe()} -> $error")
            if (error == AppError.UNKNOWN) {
                // Stack frames, without the message, to find unexpected failures.
                Log.w(TAG, e.stackTrace.take(STACK_FRAMES_LOGGED).joinToString("\n  at ", prefix = "  at "))
            }
        }
        Outcome.Failure(error)
    }

private const val TAG = "FirebaseCall"
private const val STACK_FRAMES_LOGGED = 20

/**
 * The exception type, its Firebase code and its cause, for logs. Messages are
 * left out because they can hold user data, except for network errors, whose
 * messages only describe the connection.
 */
private fun Exception.describe(): String {
    val code = when (this) {
        is FirebaseFunctionsException -> " code=$code"
        is FirebaseFirestoreException -> " code=$code"
        else -> ""
    }
    val cause = cause?.let { c ->
        val detail = if (c is java.io.IOException) ": ${c.message}" else ""
        " cause=${c.javaClass.simpleName}$detail"
    }.orEmpty()
    return "${javaClass.simpleName}$code$cause"
}

fun Exception.toAppError(): AppError = when (this) {
    is FirebaseAuthWeakPasswordException -> AppError.WEAK_PASSWORD
    is FirebaseAuthUserCollisionException -> AppError.EMAIL_ALREADY_USED
    is FirebaseAuthInvalidUserException -> AppError.INVALID_CREDENTIALS
    is FirebaseAuthInvalidCredentialsException ->
        if (errorCode == "ERROR_INVALID_EMAIL") AppError.INVALID_EMAIL else AppError.INVALID_CREDENTIALS
    is FirebaseNetworkException -> AppError.NETWORK
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> AppError.PERMISSION_DENIED
        FirebaseFirestoreException.Code.UNAVAILABLE -> AppError.NETWORK
        else -> AppError.UNKNOWN
    }
    is FirebaseFunctionsException -> when (code) {
        FirebaseFunctionsException.Code.PERMISSION_DENIED,
        FirebaseFunctionsException.Code.UNAUTHENTICATED,
        -> AppError.PERMISSION_DENIED
        FirebaseFunctionsException.Code.UNAVAILABLE,
        FirebaseFunctionsException.Code.DEADLINE_EXCEEDED,
        -> AppError.NETWORK
        // scanDriverQr uses these three for cases the merchant can act on.
        // A later callable that needs a different message must not reuse them.
        FirebaseFunctionsException.Code.NOT_FOUND -> AppError.QR_NOT_FOUND
        FirebaseFunctionsException.Code.INVALID_ARGUMENT -> AppError.QR_INVALID
        FirebaseFunctionsException.Code.FAILED_PRECONDITION -> AppError.RESTAURANT_NOT_VALIDATED
        // issueQrToken uses this for its minimum interval between two tokens.
        FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> AppError.TOO_SOON
        else -> AppError.UNKNOWN
    }
    else -> AppError.UNKNOWN
}
