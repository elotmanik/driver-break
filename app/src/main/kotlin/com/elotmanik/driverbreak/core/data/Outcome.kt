package com.elotmanik.driverbreak.core.data

import android.util.Log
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
        // Only the exception type and the mapped error: messages can hold user data.
        Log.w(TAG, "Firebase call failed: ${e.javaClass.simpleName} -> $error (cause: ${e.cause?.javaClass?.simpleName})")
        Outcome.Failure(error)
    }

private const val TAG = "FirebaseCall"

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
        else -> AppError.UNKNOWN
    }
    else -> AppError.UNKNOWN
}
