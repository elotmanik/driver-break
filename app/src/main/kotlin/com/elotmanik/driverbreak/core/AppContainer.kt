package com.elotmanik.driverbreak.core

import android.content.Context
import com.elotmanik.driverbreak.account.qr.FunctionsQrTokenRepository
import com.elotmanik.driverbreak.account.qr.QrTokenRepository
import com.elotmanik.driverbreak.account.signin.CredentialManagerGoogleProvider
import com.elotmanik.driverbreak.account.signin.GoogleCredentialProvider
import com.elotmanik.driverbreak.core.data.AuthRepository
import com.elotmanik.driverbreak.core.data.FirebaseAuthRepository
import com.elotmanik.driverbreak.core.data.FirestoreUserProfileRepository
import com.elotmanik.driverbreak.core.data.UserProfileRepository
import com.elotmanik.driverbreak.core.firebase.FirebaseSetup
import com.elotmanik.driverbreak.driver.location.FusedLocationTracker
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.search.FirestorePartnerSearchRepository
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions

/** Creates the app's repositories once. Built after Firebase is initialized. */
class AppContainer(context: Context) {
    val authRepository: AuthRepository = FirebaseAuthRepository(FirebaseAuth.getInstance())

    val userProfileRepository: UserProfileRepository =
        FirestoreUserProfileRepository(FirebaseFirestore.getInstance())

    val qrTokenRepository: QrTokenRepository =
        FunctionsQrTokenRepository(FirebaseFunctions.getInstance(FirebaseSetup.FUNCTIONS_REGION))

    val locationTracker: LocationTracker = FusedLocationTracker(context)

    val partnerSearchRepository: PartnerSearchRepository =
        FirestorePartnerSearchRepository(FirebaseFirestore.getInstance())

    val googleCredentialProvider: GoogleCredentialProvider =
        CredentialManagerGoogleProvider(CredentialManagerGoogleProvider.webClientIdFrom(context))
}
