package com.elotmanik.driverbreak.testing

import android.content.Context
import com.elotmanik.driverbreak.account.qr.QrTokenRepository
import com.elotmanik.driverbreak.account.signin.GoogleCredentialProvider
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.ProfileState
import com.elotmanik.driverbreak.core.data.UserProfileRepository
import com.elotmanik.driverbreak.core.model.UserProfile
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.NotificationPermission
import com.elotmanik.driverbreak.driver.location.SearchForeground
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart

class FakeAuthRepository(user: AuthUser? = null) : AuthRepository {
    private val user = MutableStateFlow(user)
    var nextResult: Outcome<Unit> = Outcome.Success(Unit)
    val calls = mutableListOf<String>()

    override val currentUid: Flow<String?> = this.user.map { it?.uid }

    override fun currentUser(): AuthUser? = user.value

    override suspend fun signInWithEmail(email: String, password: String): Outcome<Unit> {
        calls += "signIn:$email"
        return nextResult
    }

    override suspend fun createAccountWithEmail(email: String, password: String): Outcome<Unit> {
        calls += "create:$email"
        return nextResult
    }

    override suspend fun signInWithGoogle(idToken: String): Outcome<Unit> {
        calls += "google:$idToken"
        return nextResult
    }

    override fun signOut() {
        calls += "signOut"
        user.value = null
    }

    fun signIn(newUser: AuthUser) {
        user.value = newUser
    }
}

class FakeUserProfileRepository : UserProfileRepository {
    val profiles = MutableStateFlow<Map<String, ProfileState>>(emptyMap())
    var createResult: Outcome<Unit> = Outcome.Success(Unit)
    val created = mutableListOf<UserProfile>()

    override fun observeProfile(uid: String): Flow<ProfileState> =
        profiles.map { it[uid] ?: ProfileState.Missing }

    override suspend fun createProfile(uid: String, role: UserRole, name: String, email: String): Outcome<Unit> {
        if (createResult is Outcome.Success) {
            val profile = UserProfile(uid, role, name, email, qrToken = null, createdAt = null)
            created += profile
            setProfile(profile)
        }
        return createResult
    }

    /** Stores a profile the server has committed. */
    fun setProfile(profile: UserProfile) {
        profiles.value = profiles.value + (
            profile.uid to ProfileState.Loaded(
                profile,
                fromCache = false,
                hasPendingWrites = false,
            )
        )
    }
}

/** Issues tokens like the Cloud Function: a new one each call, written to the profile. */
class FakeQrTokenRepository(private val profiles: FakeUserProfileRepository) : QrTokenRepository {
    var failWith: Outcome.Failure? = null
    var calls = 0

    override suspend fun issueQrToken(): Outcome<String> {
        calls++
        failWith?.let { return it }
        val token = "token-$calls"
        val current = profiles.profiles.value.values
            .filterIsInstance<ProfileState.Loaded>()
            .first { it.profile.role == UserRole.DRIVER }
            .profile
        profiles.setProfile(current.copy(qrToken = token))
        return Outcome.Success(token)
    }
}

class FakeGoogleCredentialProvider(
    override val isAvailable: Boolean = true,
    var result: Outcome<String> = Outcome.Success("google-id-token"),
) : GoogleCredentialProvider {
    override suspend fun getIdToken(activityContext: Context): Outcome<String> = result
}

/** Counts location requests, so tests can check that none runs before activation. */
class FakeLocationTracker(var permissionGranted: Boolean = true) : LocationTracker {
    private val updates = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 8)
    var startCount = 0
        private set
    var activeCount = 0
        private set

    override fun hasPermission(): Boolean = permissionGranted

    override fun updates(): Flow<LocationUpdate> = updates
        .onStart {
            startCount++
            activeCount++
        }
        .onCompletion { activeCount-- }

    fun send(update: LocationUpdate) {
        updates.tryEmit(update)
    }
}

/**
 * Stands in for the location foreground service, with the same owner rule as
 * the real one. [refuse] plays Android refusing a start from the background.
 */
class FakeSearchForeground(var refuse: Boolean = false) : SearchForeground {
    var owner: Any? = null
        private set
    var startCount = 0
        private set

    val running: Boolean get() = owner != null

    override fun start(owner: Any): Boolean {
        startCount++
        if (refuse) return false
        this.owner = owner
        return true
    }

    override fun stop(owner: Any) {
        if (this.owner === owner) this.owner = null
    }
}

/** The notification permission check (#64), with the answer the system dialog would leave. */
class FakeNotificationPermission(var granted: Boolean = false) : NotificationPermission {
    override fun shouldRequest(): Boolean = !granted
}
