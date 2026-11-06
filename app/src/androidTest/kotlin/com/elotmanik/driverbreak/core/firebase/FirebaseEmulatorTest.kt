package com.elotmanik.driverbreak.core.firebase

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.core.model.UserProfile
import com.elotmanik.driverbreak.core.model.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Checks the app's Firebase wiring against the emulators: the app signs in,
 * writes a profile with the shared Firestore names and reads it back, and the
 * security rules reject what the client must never write.
 *
 * Run with the emulators started and -Pdriverbreak.useFirebaseEmulator=true.
 */
@RunWith(AndroidJUnit4::class)
class FirebaseEmulatorTest {

    private val auth get() = FirebaseAuth.getInstance()
    private val firestore get() = FirebaseFirestore.getInstance()

    @Before
    fun signInNewUser() = runTest {
        assumeTrue("Requires the Firebase emulators", BuildConfig.USE_FIREBASE_EMULATOR)
        val email = "test-${UUID.randomUUID()}@example.com"
        auth.createUserWithEmailAndPassword(email, "password-${UUID.randomUUID()}").await()
    }

    @After
    fun signOut() {
        auth.signOut()
    }

    @Test
    fun signedInUserCanCreateAndReadDriverProfile() = runTest {
        val user = requireNotNull(auth.currentUser)
        val profileRef = firestore.collection(FirestoreCollections.USERS).document(user.uid)

        profileRef.set(newProfile(user.uid, user.email.orEmpty(), UserRole.DRIVER)).await()
        val stored = profileRef.get().await().data?.let(UserProfile::fromFirestore)

        assertEquals(user.uid, stored?.uid)
        assertEquals(UserRole.DRIVER, stored?.role)
        assertEquals(null, stored?.qrToken)
    }

    @Test
    fun signedInUserCannotCreateAdminProfile() = runTest {
        val user = requireNotNull(auth.currentUser)
        val profileRef = firestore.collection(FirestoreCollections.USERS).document(user.uid)

        assertPermissionDenied {
            profileRef.set(newProfile(user.uid, user.email.orEmpty(), UserRole.ADMIN)).await()
        }
    }

    @Test
    fun signedInUserCannotCreateVisit() = runTest {
        val user = requireNotNull(auth.currentUser)
        val visitRef = firestore.collection(FirestoreCollections.VISITS).document()

        assertPermissionDenied {
            visitRef.set(
                mapOf(
                    VisitFields.ID to visitRef.id,
                    VisitFields.DRIVER_UID to user.uid,
                    VisitFields.RESTAURANT_ID to "any-restaurant",
                    VisitFields.SCANNED_AT to FieldValue.serverTimestamp(),
                    VisitFields.SCANNED_BY_UID to user.uid,
                ),
            ).await()
        }
    }

    private fun newProfile(uid: String, email: String, role: UserRole): Map<String, Any> = mapOf(
        UserFields.UID to uid,
        UserFields.ROLE to role.firestoreValue,
        UserFields.NAME to "Test user",
        UserFields.EMAIL to email,
        UserFields.CREATED_AT to FieldValue.serverTimestamp(),
    )

    private suspend fun assertPermissionDenied(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected PERMISSION_DENIED")
        } catch (e: FirebaseFirestoreException) {
            assertTrue(e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
        }
    }
}
