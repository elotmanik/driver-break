package com.elotmanik.driverbreak.driver.navigation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The navigation apps on the phone and the one the driver chose. */
interface NavigationAppRepository {
    /** Installed apps that can guide the driver to a place, sorted by name. */
    suspend fun installedApps(): List<NavigationApp>

    /** The package the driver chose, even if it was uninstalled since. Null before any choice. */
    fun chosenPackage(): String?

    fun choose(packageName: String)
}

/**
 * Finds the apps that open a `geo:` place, as Google Maps, Waze and other
 * navigation apps do. The manifest declares that intent in `<queries>`, which
 * Android 11 and above require to list them. The choice stays on the phone.
 */
class AndroidNavigationAppRepository(context: Context) : NavigationAppRepository {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override suspend fun installedApps(): List<NavigationApp> = withContext(Dispatchers.IO) {
        val packageManager = appContext.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse(PROBE_URI))
        packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            .filter { it.activityInfo.packageName != appContext.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { resolved ->
                NavigationApp(
                    packageName = resolved.activityInfo.packageName,
                    label = resolved.loadLabel(packageManager).toString(),
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    override fun chosenPackage(): String? = preferences.getString(KEY_CHOSEN_PACKAGE, null)

    override fun choose(packageName: String) {
        preferences.edit().putString(KEY_CHOSEN_PACKAGE, packageName).apply()
    }

    companion object {
        /** Holds only the chosen package name. Tests clear it. */
        const val PREFERENCES_NAME = "navigation"
        private const val KEY_CHOSEN_PACKAGE = "chosenPackage"

        /** Any place: only the apps that can open one matter. */
        private const val PROBE_URI = "geo:0,0?q=0,0"
    }
}
