package com.elotmanik.driverbreak.core.data

import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.UserFields
import com.elotmanik.driverbreak.core.model.UserProfile
import com.elotmanik.driverbreak.core.model.UserRole
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** The state of a user's `users` profile. */
sealed interface ProfileState {
    data object Loading : ProfileState

    /** Signed in, but no profile yet: the user still has to pick a role. */
    data object Missing : ProfileState

    /**
     * [fromCache] and [hasPendingWrites] are both required. A default of false
     * would claim the server has committed the document.
     * [confirmedByServer] is false for a cache hit and for a local write that
     * has not been acknowledged yet: that write can have [fromCache] false.
     */
    data class Loaded(
        val profile: UserProfile,
        val fromCache: Boolean,
        val hasPendingWrites: Boolean,
    ) : ProfileState {
        val confirmedByServer: Boolean get() = !fromCache && !hasPendingWrites
    }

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
        // MetadataChanges.INCLUDE delivers the server's answer even when it only
        // confirms what the cache said, such as a document that does not exist.
        val registration = firestore.collection(FirestoreCollections.USERS).document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                val state = when {
                    error != null -> ProfileState.Failed(error.toAppError())
                    snapshot == null -> ProfileState.Loading
                    else -> profileStateOf(
                        exists = snapshot.exists(),
                        fromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                        data = snapshot.data,
                    )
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
        // Offline, the write stays queued and await() never returns. Stop waiting
        // and let the user know; the queued write still syncs once back online.
        return withTimeoutOrNull(CREATE_PROFILE_TIMEOUT_MILLIS) { writeProfile(uid, role, name, email) }
            ?: Outcome.Failure(AppError.NETWORK)
    }

    private suspend fun writeProfile(uid: String, role: UserRole, name: String, email: String): Outcome<Unit> =
        firebaseCall {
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

    private companion object {
        const val CREATE_PROFILE_TIMEOUT_MILLIS = 15_000L
    }
}

/**
 * Maps a profile snapshot to a [ProfileState]. A missing document only means
 * "no profile yet" once the server confirms it: from the cache alone, such as
 * offline on a new phone, the profile may exist, so the state stays [ProfileState.Loading].
 * A document that exists is server-confirmed only when it is neither cached nor
 * still waiting on a local write.
 */
internal fun profileStateOf(
    exists: Boolean,
    fromCache: Boolean,
    hasPendingWrites: Boolean,
    data: Map<String, Any?>?,
): ProfileState = when {
    !exists && fromCache -> ProfileState.Loading
    !exists -> ProfileState.Missing
    else -> data?.let(UserProfile::fromFirestore)
        ?.let {
            ProfileState.Loaded(
                profile = it,
                fromCache = fromCache,
                hasPendingWrites = hasPendingWrites,
            )
        }
        ?: ProfileState.Failed(AppError.INVALID_PROFILE)
}
