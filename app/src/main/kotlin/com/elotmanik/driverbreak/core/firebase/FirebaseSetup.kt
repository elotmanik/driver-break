package com.elotmanik.driverbreak.core.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions

/** How the app connects to Firebase. */
data class FirebaseConfig(
    val useEmulator: Boolean,
    val emulatorHost: String,
)

/**
 * Initializes Firebase once, at application start.
 *
 * With a real project, Firebase is configured from google-services.json.
 * In emulator mode, the app connects to the local emulators, using a demo
 * project when google-services.json is absent.
 */
object FirebaseSetup {

    /** Demo project IDs only ever reach the emulators. Matches .firebaserc. */
    const val DEMO_PROJECT_ID = "demo-driver-break"

    const val AUTH_EMULATOR_PORT = 9099
    const val FIRESTORE_EMULATOR_PORT = 8080
    const val FUNCTIONS_EMULATOR_PORT = 5001

    /** Placeholders accepted by the emulators. Not credentials. */
    private const val DEMO_APPLICATION_ID = "1:000000000000:android:0000000000000000"
    private const val DEMO_API_KEY = "demo-api-key"

    private const val TAG = "FirebaseSetup"

    private var initialized = false

    @Synchronized
    fun initialize(context: Context, config: FirebaseConfig) {
        if (initialized) return

        val hasDefaultApp = FirebaseApp.getApps(context).isNotEmpty()
        if (!hasDefaultApp) {
            if (!config.useEmulator) {
                Log.e(TAG, "Missing google-services.json and emulator mode is off")
                return
            }
            FirebaseApp.initializeApp(context, demoOptions())
        }

        if (config.useEmulator) {
            FirebaseAuth.getInstance().useEmulator(config.emulatorHost, AUTH_EMULATOR_PORT)
            FirebaseFirestore.getInstance().useEmulator(config.emulatorHost, FIRESTORE_EMULATOR_PORT)
            FirebaseFunctions.getInstance().useEmulator(config.emulatorHost, FUNCTIONS_EMULATOR_PORT)
        }
        initialized = true
    }

    private fun demoOptions(): FirebaseOptions =
        FirebaseOptions.Builder()
            .setProjectId(DEMO_PROJECT_ID)
            .setApplicationId(DEMO_APPLICATION_ID)
            .setApiKey(DEMO_API_KEY)
            .build()
}
