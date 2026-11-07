package com.elotmanik.driverbreak.core.firebase

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseSetupTest {

    @Test
    fun demoApiKeyHasTheFormatFirebaseInstanceIdRequires() {
        // firebase-iid, used by Cloud Functions calls, checks the key matches this.
        assertTrue(Regex("^A[\\w-]{38}$").matches(FirebaseSetup.DEMO_API_KEY))
    }

    @Test
    fun demoApiKeyDoesNotLookLikeARealGoogleKey() {
        assertFalse(FirebaseSetup.DEMO_API_KEY.startsWith("AIza"))
    }

    @Test
    fun demoApplicationIdHasTheFirebaseAppIdFormat() {
        assertTrue(FirebaseSetup.DEMO_APPLICATION_ID.contains(':'))
    }
}
