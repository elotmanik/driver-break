package com.elotmanik.driverbreak

import android.app.Application
import com.elotmanik.driverbreak.core.AppContainer
import com.elotmanik.driverbreak.core.data.installFieldReporting
import com.elotmanik.driverbreak.core.firebase.FirebaseConfig
import com.elotmanik.driverbreak.core.firebase.FirebaseSetup

class DriverBreakApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        FirebaseSetup.initialize(
            context = this,
            config = FirebaseConfig(
                useEmulator = BuildConfig.USE_FIREBASE_EMULATOR,
                emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
            ),
        )
        // After Firebase init, so Crashlytics has installed its crash handler
        // and the release wrapper can hand it a redacted throwable.
        installFieldReporting()
        container = AppContainer(this)
    }
}
