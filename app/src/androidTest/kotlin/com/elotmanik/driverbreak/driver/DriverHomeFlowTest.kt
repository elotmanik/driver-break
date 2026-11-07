package com.elotmanik.driverbreak.driver

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.BuildConfig
import com.elotmanik.driverbreak.MainActivity
import com.elotmanik.driverbreak.account.qr.DriverQrTestTags
import com.elotmanik.driverbreak.core.model.UserRole
import com.elotmanik.driverbreak.core.ui.CommonTestTags
import com.elotmanik.driverbreak.driver.home.DriverHomeTestTags
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.openDriverQrCode
import com.elotmanik.driverbreak.testing.waitForTag
import com.elotmanik.driverbreak.testing.waitForTagOrFailOnError
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Tasks
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** The driver home in the real app, with the real location provider in mock mode. */
@RunWith(AndroidJUnit4::class)
class DriverHomeFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val locationClient get() = LocationServices.getFusedLocationProviderClient(context)

    @Before
    fun setUp() {
        EmulatorTestSupport.assumeEmulator()
        EmulatorTestSupport.signOut()
        val uid = EmulatorTestSupport.createSignedInUser()
        EmulatorTestSupport.createProfile(uid, UserRole.DRIVER)

        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
        shell("cmd location set-location-enabled true")
        shell("appops set ${context.packageName} android:mock_location allow")
        await(locationClient.setMockMode(true))
    }

    @After
    fun tearDown() {
        // Also runs when setUp skipped the test, before mock mode was turned on.
        if (BuildConfig.USE_FIREBASE_EMULATOR) {
            await(locationClient.setMockMode(false))
        }
        EmulatorTestSupport.signOut()
    }

    @Test
    fun driverActivatesTheSearchGetsAPositionAndStops() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForTagOrFailOnError(DriverHomeTestTags.LOOKING_FOR_FOOD)

            composeRule.onNodeWithTag(DriverHomeTestTags.LOOKING_FOR_FOOD).performClick()
            composeRule.waitForTag(DriverHomeTestTags.STOP_SEARCH)

            // The provider may start after the first mock location, so keep sending.
            composeRule.waitUntil(EmulatorTestSupport.TIMEOUT_MILLIS) {
                locationClient.setMockLocation(mockLocation())
                composeRule.onAllNodes(hasTestTag(DriverHomeTestTags.POSITION_FOUND))
                    .fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag(DriverHomeTestTags.STOP_SEARCH).performClick()
            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
        }
    }

    @Test
    fun driverOpensTheQrCodeAndComesBack() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.openDriverQrCode()

            composeRule.onNodeWithTag(CommonTestTags.BACK).performScrollTo().performClick()

            composeRule.waitForTag(DriverHomeTestTags.LOOKING_FOR_FOOD)
            composeRule.onNodeWithTag(DriverQrTestTags.QR_CODE).assertDoesNotExist()
        }
    }

    private fun mockLocation() = Location(LocationManager.GPS_PROVIDER).apply {
        latitude = 48.85
        longitude = 2.35
        accuracy = 5f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    private fun shell(command: String) {
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes() }
    }

    private fun <T> await(task: com.google.android.gms.tasks.Task<T>) {
        Tasks.await(task, EmulatorTestSupport.TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    }
}
