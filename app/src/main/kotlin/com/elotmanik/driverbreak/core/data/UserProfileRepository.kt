package com.elotmanik.driverbreak.core.data

import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.UserFields
import com.elotmanik.driverbreak.core.model.UserProfile
import com.elotmanik.driverbreak.core.model.UserRole
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** The state of a user's `users` profile. */
sealed interface ProfileState {
    data object Loading : ProfileState

    /** Signed in, but no profile yet: the user still has to pick a role. */
    data object Missing : ProfileState

    data class Loaded(val profile: UserProfile) : ProfileState

    data class Failed(val error: AppError) : ProfileState
}

interface UserProfileRepository {
    fun observeProfile(uid: String): Flow<ProfileState>

    /** Creates the profile on first launch. Only driver and merchant can be chosen. */
    suspend fun createProfile(uid: String, role: UserRole, name: String, email: String): Outcome<Unit>
}

class FirestoreUserProfileRepository(
    private val firestore: FirebaseFirestore,
) : UserProfileRepository {

    override fun observeProfile(uid: String): Flow<ProfileState> = callbackFlow {
        trySend(ProfileState.Loading)
        val registration = firestore.collection(FirestoreCollections.USERS).document(uid)
            .addSnapshotListener { snapshot, error ->
                val state = when {
                    error != null -> ProfileState.Failed(error.toAppError())
                    snapshot == null || !snapshot.exists() -> ProfileState.Missing
                    else -> snapshot.data?.let(UserProfile::fromFirestore)
                        ?.let { ProfileState.Loaded(it) }
                        ?: ProfileState.Failed(AppError.INVALID_PROFILE)
                }
                trySend(state)
            }
        awaitClose { registration.remove() }
    }

    override suspend fun createProfile(
        uid: String,
        role: UserRole,
        name: String,
        email: String,
    ): Outcome<Unit> {
        if (role !in UserRole.selectable) return Outcome.Failure(AppError.PERMISSION_DENIED)
        return firebaseCall {
            firestore.collection(FirestoreCollections.USERS).document(uid).set(
                mapOf(
                    UserFields.UID to uid,
                    UserFields.ROLE to role.firestoreValue,
                    UserFields.NAME to name,
                    UserFields.EMAIL to email,
                    UserFields.CREATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
            Unit
        }
    }
}
