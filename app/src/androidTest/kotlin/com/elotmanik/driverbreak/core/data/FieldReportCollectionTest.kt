package com.elotmanik.driverbreak.core.data

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** The debug APK, which is what CI installs, must not upload Crashlytics reports. */
@RunWith(AndroidJUnit4::class)
class FieldReportCollectionTest {

    @Test
    fun debugBuildsKeepCrashlyticsCollectionOff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA,
        )
        val enabled = info.metaData?.getBoolean("firebase_crashlytics_collection_enabled", true) ?: true
        assertFalse(enabled)
    }
}
