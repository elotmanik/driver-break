package com.elotmanik.driverbreak.core.data

import com.elotmanik.driverbreak.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStateTest {

    private val driverData: Map<String, Any?> = mapOf(
        "uid" to "u1",
        "role" to "driver",
        "name" to "Karim",
        "email" to "karim@example.com",
    )

    @Test
    fun missingDocumentFromCacheKeepsLoading() {
        // Offline on a new phone: the profile may exist on the server.
        assertEquals(
            ProfileState.Loading,
            profileStateOf(exists = false, fromCache = true, hasPendingWrites = false, data = null),
        )
    }

    @Test
    fun missingDocumentConfirmedByServerMeansNoProfile() {
        assertEquals(
            ProfileState.Missing,
            profileStateOf(exists = false, fromCache = false, hasPendingWrites = false, data = null),
        )
    }

    @Test
    fun cachedProfileIsUsed() {
        val state = profileStateOf(
            exists = true,
            fromCache = true,
            hasPendingWrites = false,
            data = driverData,
        ) as ProfileState.Loaded
        assertEquals(UserRole.DRIVER, state.profile.role)
        assertEquals(true, state.fromCache)
        assertEquals(false, state.confirmedByServer)
    }

    @Test
    fun pendingWriteIsNotServerConfirmed() {
        val state = profileStateOf(
            exists = true,
            fromCache = false,
            hasPendingWrites = true,
            data = driverData,
        ) as ProfileState.Loaded
        assertEquals(false, state.confirmedByServer)
    }

    @Test
    fun committedProfileIsServerConfirmed() {
        val state = profileStateOf(
            exists = true,
            fromCache = false,
            hasPendingWrites = false,
            data = driverData,
        ) as ProfileState.Loaded
        assertEquals(true, state.confirmedByServer)
    }

    @Test
    fun malformedProfileIsReportedAsInvalid() {
        val state = profileStateOf(
            exists = true,
            fromCache = false,
            hasPendingWrites = false,
            data = mapOf("uid" to "u1"),
        )
        assertTrue(state is ProfileState.Failed)
        assertEquals(AppError.INVALID_PROFILE, (state as ProfileState.Failed).error)
    }
}
