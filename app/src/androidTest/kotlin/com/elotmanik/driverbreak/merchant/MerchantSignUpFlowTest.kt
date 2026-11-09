package com.elotmanik.driverbreak.merchant

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.RestaurantFields
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.search.FirestorePartnerSearchRepository
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardTestTags
import com.elotmanik.driverbreak.merchant.home.MerchantHomeViewModel
import com.elotmanik.driverbreak.merchant.restaurant.RestaurantDraft
import com.elotmanik.driverbreak.merchant.signup.GeocodeResult
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpTestTags
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpViewModel
import com.elotmanik.driverbreak.testing.EmulatorFirestoreAdmin
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.FakeAddressGeocoder
import com.elotmanik.driverbreak.testing.waitForTag
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Merchant self sign-up against the Firebase emulators: the restaurant is
 * created unvalidated and the dashboard marks it pending, drivers only find
 * it once the admin validates it, and the merchant cannot validate it themselves.
 */
@RunWith(AndroidJUnit4::class)
class MerchantSignUpFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val container = ApplicationProvider.getApplicationContext<DriverBreakApplication>().container
    private val firestore get() = FirebaseFirestore.getInstance()

    /** A random spot, so restaurants left by another test cannot be nearer. */
    private val latitude = 43.0 + Random.nextDouble() * 2.0
    private val longitude = 1.0 + Random.nextDouble() * 3.0

    private lateinit var merchantUid: String
    private val createdIds = mutableListOf<String>()

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        merchantUid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(merchantUid, UserRole.MERCHANT)
    }

    @After
    fun tearDown() {
        createdIds.forEach(EmulatorFirestoreAdmin::deleteRestaurant)
        EmulatorTestSupport.signOut()
    }

    @Test
    fun merchantCreatesRestaurantProfileThatStaysPendingUntilAdminValidates() {
        val geocoder = FakeAddressGeocoder(GeocodeResult.Found(latitude, longitude))
        val homeViewModel = MerchantHomeViewModel(container.authRepository, container.merchantDashboardRepository)
        composeRule.setContent {
            DriverBreakTheme {
                MerchantHomeScreen(
                    onSignOut = {},
                    viewModel = homeViewModel,
                    signUpViewModelFactory = viewModelFactory {
                        initializer {
                            MerchantSignUpViewModel(
                                container.authRepository,
                                container.merchantRestaurantRepository,
                                geocoder,
                            )
                        }
                    },
                )
            }
        }

        composeRule.waitForTag(MerchantSignUpTestTags.SCREEN)
        type(MerchantSignUpTestTags.NAME, "Chez Marco")
        type(MerchantSignUpTestTags.ADDRESS, "12 rue de la République, Lyon")
        type(MerchantSignUpTestTags.PARKING_INFO, "stationnement souvent disponible")
        type(MerchantSignUpTestTags.OFFER_TEXT, "sandwich et boisson pour 7 euros")
        composeRule.onNodeWithTag(MerchantSignUpTestTags.SUBMIT).performScrollTo().performClick()

        var stored: List<Restaurant> = emptyList()
        // Until the server acknowledges the create, the SDK lays the pending
        // write over the server's answer, with createdAt still null.
        EmulatorTestSupport.waitFor("the restaurant on the server") {
            stored = ownRestaurantsFromServer()
            stored.isNotEmpty() && stored.all { it.createdAt != null }
        }
        val restaurant = stored.single()
        composeRule.waitForTagOrFailOnError(MerchantDashboardTestTags.pending(restaurant.id))
        createdIds += restaurant.id
        assertEquals(merchantUid, restaurant.ownerUid)
        assertEquals("Chez Marco", restaurant.name)
        assertEquals("12 rue de la République, Lyon", restaurant.address)
        assertEquals("stationnement souvent disponible", restaurant.parkingInfo)
        assertEquals("sandwich et boisson pour 7 euros", restaurant.offerText)
        assertTrue(restaurant.offerActive)
        assertEquals(false, restaurant.validated)
        assertEquals(latitude, restaurant.location.geopoint.latitude, 1e-9)
        assertEquals(longitude, restaurant.location.geopoint.longitude, 1e-9)
        assertEquals(Geo.geohashForLocation(latitude, longitude), restaurant.location.geohash)
        assertTrue(restaurant.createdAt != null)

        EmulatorFirestoreAdmin.setRestaurantValidated(restaurant.id, validated = true)

        val pending = MerchantDashboardTestTags.pending(restaurant.id)
        composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(pending)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag(MerchantDashboardTestTags.offerSwitch(restaurant.id)).assertExists()
    }

    @Test
    fun newRestaurantIsVisibleToDriversOnlyAfterAdminValidation() {
        val restaurantId = createRestaurantAsMerchant()

        EmulatorTestSupport.signOut()
        val driverUid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(driverUid, UserRole.DRIVER)
        val search = FirestorePartnerSearchRepository(firestore)
        val (driverLatitude, driverLongitude) = Geo.offset(latitude, longitude, northMeters = 300.0, eastMeters = 0.0)

        val beforeValidation = runBlocking { search.findNearestPartner(driverLatitude, driverLongitude) }
        assertTrue("Search failed: $beforeValidation", beforeValidation is Outcome.Success)
        assertNotEquals(restaurantId, (beforeValidation as Outcome.Success).value?.id)

        EmulatorFirestoreAdmin.setRestaurantValidated(restaurantId, validated = true)

        val afterValidation = runBlocking { search.findNearestPartner(driverLatitude, driverLongitude) }
        assertTrue("Search failed: $afterValidation", afterValidation is Outcome.Success)
        assertEquals(restaurantId, (afterValidation as Outcome.Success).value?.id)
    }

    @Test
    fun merchantCannotChangeValidatedField() {
        val restaurantId = createRestaurantAsMerchant()
        val document = firestore.collection(FirestoreCollections.RESTAURANTS).document(restaurantId)

        try {
            Tasks.await(document.update(RestaurantFields.VALIDATED, true), TIMEOUT_SECONDS, TimeUnit.SECONDS)
            fail("The merchant validated their own restaurant")
        } catch (e: ExecutionException) {
            val cause = e.cause
            assertTrue("Unexpected failure: $cause", cause is FirebaseFirestoreException)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, (cause as FirebaseFirestoreException).code)
        }

        assertEquals(false, ownRestaurantsFromServer().single().validated)
    }

    /** Creates a restaurant through the app's repository, signed in as the merchant. */
    private fun createRestaurantAsMerchant(): String {
        val repository = container.merchantRestaurantRepository
        val restaurantId = repository.newRestaurantId()
        val draft = RestaurantDraft(
            name = "Chez Marco",
            address = "12 rue de la République, Lyon",
            latitude = latitude,
            longitude = longitude,
            parkingInfo = "stationnement souvent disponible",
            offerText = "café offert",
            offerActive = true,
        )
        val result = runBlocking { repository.createRestaurant(restaurantId, merchantUid, draft) }
        assertEquals(Outcome.Success(Unit), result)
        createdIds += restaurantId
        return restaurantId
    }

    private fun ownRestaurantsFromServer(): List<Restaurant> {
        val snapshot = Tasks.await(
            firestore.collection(FirestoreCollections.RESTAURANTS)
                .whereEqualTo(RestaurantFields.OWNER_UID, merchantUid)
                .get(Source.SERVER),
            TIMEOUT_SECONDS,
            TimeUnit.SECONDS,
        )
        return snapshot.documents.mapNotNull { it.data?.let(Restaurant::fromFirestore) }
    }

    private fun type(tag: String, text: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performTextInput(text)
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20L
    }
}
