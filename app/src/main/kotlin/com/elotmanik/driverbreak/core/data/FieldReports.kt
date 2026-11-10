package com.elotmanik.driverbreak.core.data

import com.elotmanik.driverbreak.BuildConfig
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Receives an already redacted failure. Release builds send it to Crashlytics.
 * Debug builds leave this empty, so nothing is uploaded.
 */
internal fun interface UnexpectedFailureSink {
    fun record(failure: Throwable)
}

/**
 * A report that carries [diagnosticSummary] and the original stack frames.
 * The original throwable is never sent: its message and other fields can hold
 * user data. See SECURITY.md.
 */
internal class ReportedFailure(summary: String) : Exception(summary)

/**
 * The exception type, its Firebase code and its cause. Messages are left out
 * because they can hold user data, except for an [IOException] cause, whose
 * message only describes the connection. This is the only text a report or a
 * debug log may include.
 */
internal fun Throwable.diagnosticSummary(): String {
    val code = when (this) {
        is FirebaseFunctionsException -> " code=$code"
        is FirebaseFirestoreException -> " code=$code"
        else -> ""
    }
    val causeSummary = cause?.let { nested ->
        val detail = if (nested is IOException) ": ${nested.message}" else ""
        " cause=${nested.javaClass.simpleName}$detail"
    }.orEmpty()
    return "${javaClass.simpleName}$code$causeSummary"
}

internal fun Throwable.redactedForReport(): ReportedFailure {
    val reported = ReportedFailure(diagnosticSummary())
    reported.stackTrace = stackTrace
    cause?.let { reported.initCause(it.redactedForReport()) }
    suppressed.forEach { reported.addSuppressed(it.redactedForReport()) }
    return reported
}

internal object FieldReports {
    var sink: UnexpectedFailureSink = UnexpectedFailureSink { }

    fun recordIfUnexpected(error: AppError, failure: Exception) {
        if (error != AppError.UNKNOWN) return
        try {
            sink.record(failure.redactedForReport())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A reporting failure must not change the repository result.
        }
    }
}

/**
 * Wraps the current uncaught-exception handler. Call this only after Crashlytics
 * has installed its handler, so the handler receives the redacted throwable.
 */
internal fun installSanitizingCrashHandler(
    current: Thread.UncaughtExceptionHandler? = Thread.getDefaultUncaughtExceptionHandler(),
    setHandler: (Thread.UncaughtExceptionHandler) -> Unit = Thread::setDefaultUncaughtExceptionHandler,
) {
    setHandler { thread, throwable ->
        val redacted = try {
            throwable.redactedForReport()
        } catch (_: Exception) {
            ReportedFailure(throwable.javaClass.simpleName).also { it.stackTrace = throwable.stackTrace }
        }
        current?.uncaughtException(thread, redacted)
    }
}

/**
 * Release builds record unexpected Firebase failures and uncaught crashes.
 * Debug builds return immediately and keep the logcat path in [firebaseCall].
 */
internal fun installFieldReporting() {
    if (BuildConfig.DEBUG) return
    val crashlytics = FirebaseCrashlytics.getInstance()
    crashlytics.setCrashlyticsCollectionEnabled(true)
    FieldReports.sink = UnexpectedFailureSink { failure ->
        crashlytics.recordException(failure)
    }
    installSanitizingCrashHandler()
}
