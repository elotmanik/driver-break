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
import com.elotmanik.driverbreak.driver.bubble.BubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.BubbleSession
import com.elotmanik.driverbreak.driver.bubble.ForegroundBubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.OverlayPermission
import com.elotmanik.driverbreak.driver.bubble.SettingsOverlayPermission
import com.elotmanik.driverbreak.driver.location.AndroidNotificationPermission
import com.elotmanik.driverbreak.driver.location.ForegroundSearchLocation
import com.elotmanik.driverbreak.driver.location.FusedLocationTracker
import com.elotmanik.driverbreak.driver.location.LocationTracker
import com.elotmanik.driverbreak.driver.location.NotificationPermission
import com.elotmanik.driverbreak.driver.navigation.AndroidNavigationAppRepository
import com.elotmanik.driverbreak.driver.navigation.IntentNavigationHandoff
import com.elotmanik.driverbreak.driver.navigation.NavigationAppRepository
import com.elotmanik.driverbreak.driver.navigation.NavigationHandoff
import com.elotmanik.driverbreak.driver.search.FirestorePartnerSearchRepository
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.driver.voice.AndroidVoiceInput
import com.elotmanik.driverbreak.driver.voice.AndroidVoiceOutput
import com.elotmanik.driverbreak.driver.voice.AnswerSound
import com.elotmanik.driverbreak.driver.voice.ToneAnswerSound
import com.elotmanik.driverbreak.driver.voice.VoiceInput
import com.elotmanik.driverbreak.driver.voice.VoiceOutput
import com.elotmanik.driverbreak.merchant.dashboard.FirestoreMerchantDashboardRepository
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardRepository
import com.elotmanik.driverbreak.merchant.restaurant.FirestoreMerchantRestaurantRepository
import com.elotmanik.driverbreak.merchant.restaurant.MerchantRestaurantRepository
import com.elotmanik.driverbreak.merchant.scan.FunctionsVisitScanRepository
import com.elotmanik.driverbreak.merchant.scan.VisitScanRepository
import com.elotmanik.driverbreak.merchant.signup.AddressGeocoder
import com.elotmanik.driverbreak.merchant.signup.AndroidAddressGeocoder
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

    /** The foreground service that keeps an activated search running behind a navigation app (#30). */
    val searchLocation: ForegroundSearchLocation = ForegroundSearchLocation(context)

    /** Asked when the search starts, so that service's notification shows on API 33 and up (#64). */
    val notificationPermission: NotificationPermission = AndroidNotificationPermission(context)

    val bubbleSession: BubbleSession = BubbleSession()

    val overlayPermission: OverlayPermission = SettingsOverlayPermission(context)

    val bubbleOverlay: BubbleOverlay = ForegroundBubbleOverlay(context, bubbleSession)

    val partnerSearchRepository: PartnerSearchRepository =
        FirestorePartnerSearchRepository(FirebaseFirestore.getInstance())

    val merchantDashboardRepository: MerchantDashboardRepository =
        FirestoreMerchantDashboardRepository(FirebaseFirestore.getInstance())

    val visitScanRepository: VisitScanRepository =
        FunctionsVisitScanRepository(FirebaseFunctions.getInstance(FirebaseSetup.FUNCTIONS_REGION))

    /** The text-to-speech engine starts on the first announcement, not here. */
    val voiceOutput: VoiceOutput = AndroidVoiceOutput(context)

    val voiceInput: VoiceInput = AndroidVoiceInput(context)

    val answerSound: AnswerSound = ToneAnswerSound()

    val navigationAppRepository: NavigationAppRepository = AndroidNavigationAppRepository(context)

    val navigationHandoff: NavigationHandoff = IntentNavigationHandoff(context, navigationAppRepository)

    val merchantRestaurantRepository: MerchantRestaurantRepository =
        FirestoreMerchantRestaurantRepository(FirebaseFirestore.getInstance())

    val addressGeocoder: AddressGeocoder = AndroidAddressGeocoder(context)

    val googleCredentialProvider: GoogleCredentialProvider =
        CredentialManagerGoogleProvider(CredentialManagerGoogleProvider.webClientIdFrom(context))
}
