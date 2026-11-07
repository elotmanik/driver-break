package com.elotmanik.driverbreak.driver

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
 * One test on purpose. Turning location back on reaches the fused provider
 * asynchronously, and on CI (API 34, Play services 23.18) a request made right
 * after that got no positions. Here location is turned off only once, after
 * the fix, and turned back on only in tearDown.
 */
@RunWith(AndroidJUnit4::class)
class FusedLocationTrackerTest {

    private val mockLocation = MockLocation()
    private val tracker = FusedLocationTracker(InstrumentationRegistry.getInstrumentation().targetContext)

    @Before
    fun setUp() {
        mockLocation.start()
    }

    @After
    fun tearDown() {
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
