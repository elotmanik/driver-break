package com.elotmanik.driverbreak.driver

import android.Manifest
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.driver.navigation.AndroidNavigationAppRepository
import com.elotmanik.driverbreak.driver.navigation.NavigationAppTestTags
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.driver.voice.VoiceOfferTestTags
import com.elotmanik.driverbreak.testing.EmulatorFirestoreAdmin
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.FakeNavigationActivity
import com.elotmanik.driverbreak.testing.MockLocation
import com.elotmanik.driverbreak.testing.SeedRestaurant
import com.elotmanik.driverbreak.testing.allowNotifications
import com.elotmanik.driverbreak.testing.grantRuntimePermission
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.UUID

/**
 * The full journey across apps, with UI Automator: the driver picks a
 * navigation app, finds a partner against the Firestore emulator, taps ✓, and
 * UI Automator checks that the route to that restaurant opened in the chosen app.
 *
 * The navigation app is [FakeNavigationActivity], which the test APK declares
 * for `geo:` places. To Android it is another app, like Waze or Google Maps.
 * Waze and Google Maps themselves are checked on a phone (see TESTING.md).
 */
@RunWith(AndroidJUnit4::class)
class NavigationHandoffJourneyTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device by lazy { UiDevice.getInstance(instrumentation) }

    /** The test APK, which holds the fake navigation app. */
    private val navigationPackage get() = instrumentation.context.packageName

    private val mockLocation by lazy { MockLocation() }
    private var restaurant: SeedRestaurant? = null

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        val uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)
        forgetNavigationChoice()
        restaurant = seedPartner()
        mockLocation.start()
        // The search asks for the microphone and, from API 33, notifications too (#64).
        // Granted, so no dialog covers the app.
        grantRuntimePermission(Manifest.permission.RECORD_AUDIO)
        allowNotifications()
    }

    @After
    fun tearDown() {
        if (BuildConfig.USE_FIREBASE_EMULATOR) {
            leaveFakeNavigationApp()
            mockLocation.stop()
            restaurant?.let { EmulatorFirestoreAdmin.deleteRestaurant(it.id) }
            forgetNavigationChoice()
        }
        EmulatorTestSupport.signOut()
    }

    @Test
    fun acceptingAnOfferStartsTheRouteInTheChosenNavigationApp() {
        val partner = requireNotNull(restaurant)
        ActivityScenario.launch(MainActivity::class.java).use {
            // The driver picks the navigation app on the home screen, car stopped.
            composeRule.waitForTagOrFailOnError(NavigationAppTestTags.option(navigationPackage))
            composeRule.onNodeWithTag(NavigationAppTestTags.option(navigationPackage)).performScrollTo().performClick()
            composeRule.onNodeWithTag(NavigationAppTestTags.option(navigationPackage)).assertIsSelected()

            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performScrollTo().performClick()
            composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
                mockLocation.send(ORIGIN_LATITUDE, ORIGIN_LONGITUDE)
                if (composeRule.onAllNodes(hasTestTag(CommonTestTags.ERROR_MESSAGE)).fetchSemanticsNodes().isNotEmpty()) {
                    throw AssertionError("The partner search failed")
                }
                composeRule.onAllNodes(hasTestTag(VoiceOfferTestTags.ACCEPT)).fetchSemanticsNodes().isNotEmpty()
            }

            // The driver taps ✓. Compose clicks the button itself: UI Automator only
            // sees its description node, which is not the clickable one (CI run 42526657680).
            composeRule.onNodeWithTag(VoiceOfferTestTags.ACCEPT).performScrollTo().performClick()

            // From here the journey leaves the app, so UI Automator follows it. The wait
            // goes through the Compose rule, whose test dispatcher runs the app's main
            // thread work, including the hand-off, only while the rule is polled.
            val routeSelector = By.pkg(navigationPackage).desc(FakeNavigationActivity.ROUTE_DESCRIPTION)
            try {
                composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) { device.hasObject(routeSelector) }
            } catch (e: ComposeTimeoutException) {
                throw AssertionError("The navigation app did not open. On screen: ${screenError()}", e)
            }
            val route = device.findObject(routeSelector)
            assertNotNull("The navigation app closed", route)
            val point = String.format(Locale.ROOT, "%.6f,%.6f", partner.latitude, partner.longitude)
            assertEquals("geo:$point?q=$point(Chez%20Marco)", route.text)
        }
    }

    /** The app's error message, if the hand-off failed and the driver home shows one. */
    private fun screenError(): String? = runCatching {
        composeRule.onAllNodes(hasTestTag(CommonTestTags.ERROR_MESSAGE)).fetchSemanticsNodes()
            .firstOrNull()
            ?.config
            ?.getOrElseNullable(SemanticsProperties.Text) { null }
            ?.joinToString { it.text }
    }.getOrNull()

    /** Returns to the app, so the next test does not start under the fake navigation app. */
    private fun leaveFakeNavigationApp() {
        if (device.hasObject(By.pkg(navigationPackage))) {
            device.pressBack()
            device.wait(Until.gone(By.pkg(navigationPackage)), EmulatorTestSupport.TIMEOUT_MILLIS)
        }
    }

    private fun forgetNavigationChoice() {
        instrumentation.targetContext
            .getSharedPreferences(AndroidNavigationAppRepository.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun seedPartner(): SeedRestaurant {
        val (latitude, longitude) = Geo.offset(ORIGIN_LATITUDE, ORIGIN_LONGITUDE, northMeters = 300.0, eastMeters = 0.0)
        val seed = SeedRestaurant(
            id = "navigation-handoff-${UUID.randomUUID()}",
            name = "Chez Marco",
            latitude = latitude,
            longitude = longitude,
            geohash = Geo.geohashForLocation(latitude, longitude),
            offerText = "sandwich et boisson à 7 euros",
            validated = true,
            offerActive = true,
        )
        EmulatorFirestoreAdmin.createRestaurant(seed)
        return seed
    }

    private companion object {
        // Away from the other suites' seeds, so their restaurants never come nearer.
        const val ORIGIN_LATITUDE = 43.6
        const val ORIGIN_LONGITUDE = 1.44
    }
}
