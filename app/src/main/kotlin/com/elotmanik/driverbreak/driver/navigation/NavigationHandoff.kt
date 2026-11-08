package com.elotmanik.driverbreak.driver.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class RouteStart {
    STARTED,

    /** No app on the phone could open the route. */
    NO_NAVIGATION_APP,
}

/**
 * Starts the route to the restaurant in the driver's navigation app, once the
 * driver accepts an offer. Behind an interface so tests use a fake.
 */
interface NavigationHandoff {
    suspend fun startRoute(destination: NavigationDestination): RouteStart
}

/**
 * Opens the chosen app with the URI that starts guidance in it (see
 * [NavigationRoutes]). If that app rejects its own URI, for example an old
 * version, it gets the `geo:` place instead.
 */
class IntentNavigationHandoff(
    context: Context,
    private val apps: NavigationAppRepository,
) : NavigationHandoff {
    private val appContext = context.applicationContext

    override suspend fun startRoute(destination: NavigationDestination): RouteStart {
        val target = resolveNavigationTarget(apps.installedApps(), apps.chosenPackage())
        return withContext(Dispatchers.Main.immediate) {
            val started = when (target) {
                is NavigationTarget.App ->
                    open(NavigationRoutes.routeUriFor(target.packageName, destination), target.packageName) ||
                        open(NavigationRoutes.geoUri(destination), target.packageName)
                NavigationTarget.SystemDefault -> open(NavigationRoutes.geoUri(destination), packageName = null)
                NavigationTarget.None -> false
            }
            if (started) RouteStart.STARTED else RouteStart.NO_NAVIGATION_APP
        }
    }

    private fun open(uri: String, packageName: String?): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            // Started from the application context, and the route belongs in the navigation app's own task.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (packageName != null) intent.setPackage(packageName)
        return try {
            appContext.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
