package com.elotmanik.driverbreak.core.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.google.firebase.functions.FirebaseFunctions

/** How the app connects to Firebase. */
data class FirebaseConfig(
    val useEmulator: Boolean,
    val emulatorHost: String,
)

/**
 * Initializes Firebase once, at application start.
 *
 * With a real project, Firebase is configured from google-services.json, and
 * the app fails to start without it. In emulator mode, the app connects to the
 * local emulators, using a demo project when google-services.json is absent.
 */
object FirebaseSetup {

    /** Demo project IDs only ever reach the emulators. Matches .firebaserc. */
    const val DEMO_PROJECT_ID = "demo-driver-break"

    const val AUTH_EMULATOR_PORT = 9099
    const val FIRESTORE_EMULATOR_PORT = 8080
    const val FUNCTIONS_EMULATOR_PORT = 5001

    /** Region of the Cloud Functions. Matches FUNCTIONS_REGION in functions/src/options.ts. */
    const val FUNCTIONS_REGION = "europe-west1"

    /** Placeholders accepted by the emulators. Not credentials. */
    internal const val DEMO_APPLICATION_ID = "1:000000000000:android:0000000000000000"

    /**
     * Not a credential. It must still look like an API key, an "A" and 38 letters,
     * digits, '_' or '-': the Instance ID library used by Cloud Functions calls
     * rejects any other format before the request is sent.
     */
    internal const val DEMO_API_KEY = "Ademo-driver-break-emulator-only-key000"

    private var initialized = false

    @Synchronized
    fun initialize(context: Context, config: FirebaseConfig) {
        if (initialized) return

        val hasDefaultApp = FirebaseApp.getApps(context).isNotEmpty()
        if (!hasDefaultApp) {
            check(config.useEmulator) {
                "No Firebase app: add app/google-services.json or build in emulator mode"
            }
            FirebaseApp.initializeApp(context, demoOptions())
        }

        if (config.useEmulator) {
            val firestore = FirebaseFirestore.getInstance()
            // Keep emulator data out of the on-device cache, so it never mixes
            // with a real project and every run starts from the emulator state.
            firestore.firestoreSettings = firestoreSettings {
                setLocalCacheSettings(memoryCacheSettings {})
            }
            firestore.useEmulator(config.emulatorHost, FIRESTORE_EMULATOR_PORT)
            FirebaseAuth.getInstance().useEmulator(config.emulatorHost, AUTH_EMULATOR_PORT)
            FirebaseFunctions.getInstance(FUNCTIONS_REGION).useEmulator(config.emulatorHost, FUNCTIONS_EMULATOR_PORT)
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
