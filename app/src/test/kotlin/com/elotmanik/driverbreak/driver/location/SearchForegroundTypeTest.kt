package com.elotmanik.driverbreak.driver.location

import android.content.pm.ServiceInfo
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The microphone foreground type is added only when RECORD_AUDIO is granted,
 * and only on the API levels that have it (#89). Without it, startForeground
 * on API 34 throws and the search would stop.
 */
class SearchForegroundTypeTest {

    @Test
    fun belowTheTypedForegroundApiThereIsNoType() {
        assertEquals(0, searchForegroundServiceType(Build.VERSION_CODES.O, recordAudioGranted = true))
        assertEquals(0, searchForegroundServiceType(Build.VERSION_CODES.P, recordAudioGranted = false))
    }

    @Test
    fun beforeTheMicrophoneTypeExistsTheServiceStaysLocationOnly() {
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            searchForegroundServiceType(Build.VERSION_CODES.Q, recordAudioGranted = true),
        )
    }

    @Test
    fun withoutRecordAudioTheServiceStaysLocationOnly() {
        listOf(Build.VERSION_CODES.R, Build.VERSION_CODES.UPSIDE_DOWN_CAKE, 37).forEach { sdk ->
            assertEquals(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                searchForegroundServiceType(sdk, recordAudioGranted = false),
            )
        }
    }

    @Test
    fun withRecordAudioTheServiceIsLocationAndMicrophone() {
        val both = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        listOf(Build.VERSION_CODES.R, Build.VERSION_CODES.UPSIDE_DOWN_CAKE, 37).forEach { sdk ->
            assertEquals(both, searchForegroundServiceType(sdk, recordAudioGranted = true))
        }
    }
}
