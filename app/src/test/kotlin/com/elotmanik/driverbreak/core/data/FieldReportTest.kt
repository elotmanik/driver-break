package com.elotmanik.driverbreak.core.data

import com.elotmanik.driverbreak.BuildConfig
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Constructor

/**
 * Release reports use the same text as the debug log: type, Firebase code and
 * cause, never the exception message, except an IOException cause.
 */
class FieldReportTest {

    @After
    fun resetSink() {
        FieldReports.sink = UnexpectedFailureSink { }
    }

    @Test
    fun unknownFirebaseFailureIsReportedWithoutItsMessageOrDetails() = runBlocking {
        val secret = "driver@example.com qr-token-secret"
        val failure = functionsError(FirebaseFunctionsException.Code.INTERNAL, secret, "offer text secret")
        val recorded = record {
            val outcome = firebaseCall { throw failure }
            assertEquals(Outcome.Failure(AppError.UNKNOWN), outcome)
        }

        val report = recorded.single()
        assertTrue(report is ReportedFailure)
        assertEquals(failure.diagnosticSummary(), report.message)
        assertEquals("FirebaseFunctionsException code=INTERNAL", report.message)
        assertFalse(report.message!!.contains(secret))
        assertFalse(report.message!!.contains("offer text"))
        assertEquals(failure.stackTrace.toList(), report.stackTrace.toList())
    }

    @Test
    fun expectedFirebaseFailuresAreNotReported() = runBlocking {
        val recorded = record {
            assertEquals(
                Outcome.Failure(AppError.NETWORK),
                firebaseCall { throw functionsError(FirebaseFunctionsException.Code.UNAVAILABLE, "offline secret") },
            )
            assertEquals(
                Outcome.Failure(AppError.QR_NOT_FOUND),
                firebaseCall { throw functionsError(FirebaseFunctionsException.Code.NOT_FOUND, "token secret") },
            )
        }
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun cancellationIsRethrownAndNotReported() = runBlocking {
        val recorded = record {
            try {
                firebaseCall<Unit> { throw CancellationException("stop secret") }
                error("cancellation should leave firebaseCall")
            } catch (_: CancellationException) {
                // expected
            }
        }
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun causeMessageIsKeptOnlyForAnIoException() {
        val secret = "email@example.com"
        val io = IOException("connection reset", IllegalStateException(secret))
        val failure = IllegalStateException("outer $secret", io)

        val report = failure.redactedForReport()

        assertEquals("IllegalStateException cause=IOException: connection reset", report.message)
        assertEquals("IOException cause=IllegalStateException", report.cause!!.message)
        assertEquals("IllegalStateException", report.cause!!.cause!!.message)
        assertFalse(report.message!!.contains(secret))
        assertFalse(report.cause!!.message!!.contains(secret))
        assertFalse(report.cause!!.cause!!.message!!.contains(secret))
        assertEquals(failure.stackTrace.toList(), report.stackTrace.toList())
        assertEquals(io.stackTrace.toList(), report.cause!!.stackTrace.toList())
    }

    @Test
    fun suppressedExceptionMessagesAreLeftOut() {
        val failure = IllegalStateException("outer secret")
        failure.addSuppressed(IllegalArgumentException("qr-token-secret"))

        val report = failure.redactedForReport()

        assertEquals("IllegalStateException", report.message)
        assertEquals("IllegalArgumentException", report.suppressed.single().message)
        assertFalse(report.suppressed.single().message!!.contains("qr-token"))
    }

    @Test
    fun aReportingFailureStillReturnsTheRepositoryResult() = runBlocking {
        FieldReports.sink = UnexpectedFailureSink { throw IllegalStateException("reporter down") }

        val outcome = firebaseCall<Unit> { throw IllegalStateException("driver@example.com") }

        assertEquals(Outcome.Failure(AppError.UNKNOWN), outcome)
    }

    @Test
    fun crashHandlerForwardsTheRedactedThrowableAndItsStack() {
        val secret = "token-secret"
        val failure = IllegalStateException(secret)
        var forwarded: Throwable? = null
        installSanitizingCrashHandler(
            current = Thread.UncaughtExceptionHandler { _, throwable -> forwarded = throwable },
            setHandler = { handler -> handler.uncaughtException(Thread.currentThread(), failure) },
        )

        val report = forwarded!!
        assertTrue(report is ReportedFailure)
        assertEquals("IllegalStateException", report.message)
        assertFalse(report.message!!.contains(secret))
        assertEquals(failure.stackTrace.toList(), report.stackTrace.toList())
    }

    @Test
    fun debugInstallerDoesNotEnableReporting() {
        // Release unit tests would reach FirebaseCrashlytics before Firebase is initialized.
        assumeTrue(BuildConfig.DEBUG)
        val sentinel = UnexpectedFailureSink { }
        FieldReports.sink = sentinel

        installFieldReporting()

        assertSame(sentinel, FieldReports.sink)
    }

    @Test
    fun aCyclicSuppressedGraphDropsMessagesAndFinishes() {
        val first = IllegalStateException("first-secret")
        val second = IllegalStateException("second-secret")
        first.addSuppressed(second)
        second.addSuppressed(first)

        val report = first.redactedForReport()

        assertNoSecret(report)
        assertEquals("IllegalStateException", report.message)
        assertEquals("IllegalStateException", report.suppressed.single().message)
        assertEquals("IllegalStateException", report.suppressed.single().suppressed.single().message)
        assertEquals(0, report.suppressed.single().suppressed.single().suppressed.size)
    }

    @Test
    fun aDeepCauseChainStopsAtTheDepthCap() {
        var current: Throwable = IllegalStateException("leaf-secret")
        repeat(MAX_REPORT_DEPTH + 4) { level ->
            current = IllegalStateException("level-$level-secret", current)
        }

        val report = current.redactedForReport()

        assertEquals(MAX_REPORT_DEPTH + 1, causeCount(report))
        assertNoSecret(report)
    }

    @Test
    fun crashHandlerFallsBackWhenRedactionThrows() {
        val failure = ExplodingStack("token-secret")
        var forwarded: Throwable? = null
        installSanitizingCrashHandler(
            current = Thread.UncaughtExceptionHandler { _, throwable -> forwarded = throwable },
            setHandler = { handler -> handler.uncaughtException(Thread.currentThread(), failure) },
        )

        val report = forwarded!!
        assertTrue(report is ReportedFailure)
        assertEquals("ExplodingStack", report.message)
        assertFalse(report.message!!.contains("token-secret"))
        assertEquals(null, report.cause)
    }

    private fun record(block: suspend () -> Unit): List<Throwable> {
        val recorded = mutableListOf<Throwable>()
        FieldReports.sink = UnexpectedFailureSink { recorded += it }
        runBlocking { block() }
        return recorded
    }

    private fun functionsError(
        code: FirebaseFunctionsException.Code,
        message: String,
        details: Any? = null,
    ): FirebaseFunctionsException {
        val constructor: Constructor<*> = FirebaseFunctionsException::class.java.getDeclaredConstructor(
            String::class.java,
            FirebaseFunctionsException.Code::class.java,
            Any::class.java,
        )
        constructor.isAccessible = true
        return constructor.newInstance(message, code, details) as FirebaseFunctionsException
    }

    private fun causeCount(root: Throwable): Int {
        var count = 0
        var node: Throwable? = root
        while (node != null) {
            count += 1
            node = node.cause
        }
        return count
    }

    private fun assertNoSecret(root: Throwable) {
        val pending = ArrayDeque<Throwable>()
        pending.add(root)
        val seen = ArrayList<Throwable>()
        while (pending.isNotEmpty()) {
            val node = pending.removeFirst()
            if (seen.any { it === node }) continue
            seen.add(node)
            assertFalse(node.message.orEmpty().contains("secret"))
            node.cause?.let { pending.add(it) }
            node.suppressed.forEach { pending.add(it) }
        }
    }

    /** getStackTrace throws, which is what redaction does when it copies the stack. */
    private class ExplodingStack(message: String) : Exception(message) {
        override fun getStackTrace(): Array<StackTraceElement> = throw StackOverflowError("stack-secret")
    }
}
