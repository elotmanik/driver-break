package com.elotmanik.driverbreak.testing

import android.os.SystemClock
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.core.firebase.FirebaseSetup
import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.UserFields
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.junit.Assume.assumeTrue
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Helpers for instrumented tests that run against the Firebase emulators. */
object EmulatorTestSupport {

    const val TIMEOUT_MILLIS = 20_000L
    const val PASSWORD = "password-123"

    private val auth get() = FirebaseAuth.getInstance()
    private val firestore get() = FirebaseFirestore.getInstance()

    fun assumeEmulator() {
        assumeTrue("Requires the Firebase emulators", BuildConfig.USE_FIREBASE_EMULATOR)
    }

    fun uniqueEmail(): String = "test-${UUID.randomUUID()}@example.com"

    /** Creates an email account and leaves it signed in. Returns its uid. */
    fun createSignedInUser(email: String = uniqueEmail()): String {
        val result = Tasks.await(auth.createUserWithEmailAndPassword(email, PASSWORD), TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        return requireNotNull(result.user).uid
    }

    /** Writes the signed-in user's own profile, as role selection does. */
    fun createProfile(uid: String, role: UserRole) {
        val email = auth.currentUser?.email.orEmpty()
        Tasks.await(
            firestore.collection(FirestoreCollections.USERS).document(uid).set(
                mapOf(
                    UserFields.UID to uid,
                    UserFields.ROLE to role.firestoreValue,
                    UserFields.NAME to "Test user",
                    UserFields.EMAIL to email,
                    UserFields.CREATED_AT to FieldValue.serverTimestamp(),
                ),
            ),
            TIMEOUT_MILLIS,
            TimeUnit.MILLISECONDS,
        )
    }

    /** Changes the signed-in user's name. Rules allow this and nothing else. */
    fun updateOwnName(uid: String, name: String) {
        Tasks.await(
            firestore.collection(FirestoreCollections.USERS).document(uid)
                .update(UserFields.NAME, name),
            TIMEOUT_MILLIS,
            TimeUnit.MILLISECONDS,
        )
    }

    fun signOut() {
        auth.signOut()
    }

    /** Reads one field of a restaurant the signed-in user is allowed to read. */
    fun restaurantField(restaurantId: String, field: String): Any? {
        val snapshot = Tasks.await(
            firestore.collection(FirestoreCollections.RESTAURANTS).document(restaurantId)
                .get(Source.SERVER),
            TIMEOUT_MILLIS,
            TimeUnit.MILLISECONDS,
        )
        return snapshot.get(field)
    }

    /** Reads the user's own profile field from the server. */
    fun profileField(uid: String, field: String): Any? {
        val snapshot = Tasks.await(
            firestore.collection(FirestoreCollections.USERS).document(uid)
                .get(com.google.firebase.firestore.Source.SERVER),
            TIMEOUT_MILLIS,
            TimeUnit.MILLISECONDS,
        )
        return snapshot.get(field)
    }

    /**
     * Sets the user's qrTokenIssuedAt to an old date, as if the minimum interval
     * between two QR tokens had passed. The rules keep this field out of clients'
     * reach, so this goes through the Firestore emulator's REST API as its owner,
     * which bypasses the rules. Works only against the emulator.
     */
    fun backdateQrTokenIssue(uid: String) {
        val field = UserFields.QR_TOKEN_ISSUED_AT
        val url = URL(
            "http://${BuildConfig.FIREBASE_EMULATOR_HOST}:${FirebaseSetup.FIRESTORE_EMULATOR_PORT}" +
                "/v1/projects/${FirebaseSetup.DEMO_PROJECT_ID}/databases/(default)/documents/" +
                "${FirestoreCollections.USERS}/$uid?updateMask.fieldPaths=$field&currentDocument.exists=true",
        )
        val body = """{"fields":{"$field":{"timestampValue":"2020-01-01T00:00:00Z"}}}"""
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PATCH"
            connection.doOutput = true
            connection.connectTimeout = TIMEOUT_MILLIS.toInt()
            connection.readTimeout = TIMEOUT_MILLIS.toInt()
            connection.setRequestProperty("Authorization", "Bearer owner")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray()) }
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Could not backdate $field: HTTP ${connection.responseCode}"
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Polls [condition] until it holds or the timeout passes. */
    fun waitFor(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Timed out waiting for $description" }
            SystemClock.sleep(POLL_INTERVAL_MILLIS)
        }
    }

    private const val POLL_INTERVAL_MILLIS = 200L
}

/** From app launch or sign-in, goes from the driver home to the QR code screen. */
fun ComposeTestRule.openDriverQrCode() {
    waitForTagOrFailOnError(DriverHomeTestTags.SHOW_QR)
    onNodeWithTag(DriverHomeTestTags.SHOW_QR).performScrollTo().performClick()
    waitForTagOrFailOnError(DriverQrTestTags.QR_CODE)
}

/** Waits until a node with [tag] is in the tree. */
fun ComposeTestRule.waitForTag(tag: String) {
    waitForNode(hasTestTag(tag))
}

fun ComposeTestRule.waitForNode(matcher: SemanticsMatcher) {
    waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }
}

/**
 * Waits for [tag], failing early with the on-screen error message when an
 * error appears instead.
 */
fun ComposeTestRule.waitForTagOrFailOnError(tag: String) {
    val errorTag = com.elotmanik.driverbreak.core.ui.CommonTestTags.ERROR_MESSAGE
    waitForNode(hasTestTag(tag) or hasTestTag(errorTag))
    val errors = onAllNodes(hasTestTag(errorTag)).fetchSemanticsNodes()
    if (onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty() && errors.isNotEmpty()) {
        val text = errors.first().config
            .getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }
            ?.joinToString { it.text }
        throw AssertionError("Expected $tag but the screen shows the error: $text")
    }
}
