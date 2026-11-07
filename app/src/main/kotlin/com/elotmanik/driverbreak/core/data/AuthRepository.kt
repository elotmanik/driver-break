package com.elotmanik.driverbreak.core.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await

/** The signed-in Firebase Authentication user. */
data class AuthUser(
    val uid: String,
    val email: String?,
    val displayName: String?,
)

interface AuthRepository {
    /** The signed-in user's uid, or null when signed out. */
    val currentUid: Flow<String?>

    fun currentUser(): AuthUser?

    suspend fun signInWithEmail(email: String, password: String): Outcome<Unit>

    suspend fun createAccountWithEmail(email: String, password: String): Outcome<Unit>

    suspend fun signInWithGoogle(idToken: String): Outcome<Unit>

    fun signOut()
}

class FirebaseAuthRepository(
    private val auth: FirebaseAuth,
) : AuthRepository {

    override val currentUid: Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    override fun currentUser(): AuthUser? =
        auth.currentUser?.let { AuthUser(uid = it.uid, email = it.email, displayName = it.displayName) }

    override suspend fun signInWithEmail(email: String, password: String): Outcome<Unit> = firebaseCall {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        Unit
    }

    override suspend fun createAccountWithEmail(email: String, password: String): Outcome<Unit> = firebaseCall {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
        Unit
    }

    override suspend fun signInWithGoogle(idToken: String): Outcome<Unit> = firebaseCall {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        Unit
    }

    override fun signOut() {
        auth.signOut()
    }
}
