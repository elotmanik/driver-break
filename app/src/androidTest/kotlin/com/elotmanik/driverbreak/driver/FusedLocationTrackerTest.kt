package com.elotmanik.driverbreak.driver

import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.elotmanik.driverbreak.driver.location.FusedLocationTracker
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.testing.EmulatorTestSupport
import com.elotmanik.driverbreak.testing.MockLocation
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real tracker, with no ViewModel to cancel it: a terminal update must end
 * the flow by itself, or the location request would leak.
 *
 * An activity stays open during the test. The app only holds "while in use"
 * location, and on API 34 the fused provider gives no positions to an app
 * with nothing on screen.
 */
@RunWith(AndroidJUnit4::class)
class FusedLocationTrackerTest {

    private val mockLocation = MockLocation()
    private val tracker = FusedLocationTracker(InstrumentationRegistry.getInstrumentation().targetContext)
    private lateinit var foreground: ActivityScenario<ComponentActivity>

    @Before
    fun setUp() {
        mockLocation.start()
        foreground = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        if (::foreground.isInitialized) {
            foreground.close()
        }
        mockLocation.stop()
    }

    @Test
    fun turningLocationOffReportsUnavailableAndEndsTheFlowBeforeAndAfterRequesting() = runBlocking {
        // Collected on the main thread, like the ViewModel does.
        val updates = CopyOnWriteArrayList<LocationUpdate>()
        val collection = launch(Dispatchers.Main) { tracker.updates().collect { updates += it } }
        EmulatorTestSupport.waitFor("a position") {
            mockLocation.send()
            updates.isNotEmpty()
        }

        mockLocation.setLocationEnabled(false)

        withTimeout(EmulatorTestSupport.TIMEOUT_MILLIS) { collection.join() }
        assertTrue("first update: ${updates.first()::class.simpleName}", updates.first() is LocationUpdate.Position)
        assertEquals(LocationUpdate.Unavailable, updates.last())

        // Location is still off: a new collection ends at once, without requesting.
        val whileOff = withTimeout(EmulatorTestSupport.TIMEOUT_MILLIS) { tracker.updates().toList() }
        assertEquals(listOf<LocationUpdate>(LocationUpdate.Unavailable), whileOff)
    }
}
