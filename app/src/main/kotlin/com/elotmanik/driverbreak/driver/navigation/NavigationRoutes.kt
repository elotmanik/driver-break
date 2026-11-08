package com.elotmanik.driverbreak.driver.navigation

import java.net.URLEncoder
import java.util.Locale

/**
 * Where the driver is sent: the restaurant's name and position. Never the
 * driver's own position, which the navigation app finds by itself.
 */
data class NavigationDestination(
    val name: String,
    val latitude: Double,
    val longitude: Double,
)

/** An installed app that can guide the driver to a place. */
data class NavigationApp(
    val packageName: String,
    val label: String,
)

/** Which app the hand-off opens. */
sealed interface NavigationTarget {
    /** The app the driver chose, or the only one installed. */
    data class App(val packageName: String) : NavigationTarget

    /**
     * Several apps and no choice, or the chosen one was uninstalled. Nothing is
     * opened: Android's default or chooser would not be the driver's choice,
     * and a plain place would not start guidance.
     */
    data object NotChosen : NavigationTarget

    /** No app on the phone can guide the driver. */
    data object None : NavigationTarget
}

/** The driver's choice wins while that app is installed. A single app needs no choice. */
fun resolveNavigationTarget(installed: List<NavigationApp>, chosenPackage: String?): NavigationTarget = when {
    chosenPackage != null && installed.any { it.packageName == chosenPackage } -> NavigationTarget.App(chosenPackage)
    installed.size == 1 -> NavigationTarget.App(installed.single().packageName)
    installed.isEmpty() -> NavigationTarget.None
    else -> NavigationTarget.NotChosen
}

/**
 * The URIs that start a route. Google Maps and Waze each have one that starts
 * turn-by-turn guidance right away. Any other app gets the standard `geo:` URI,
 * which every navigation app handles.
 */
object NavigationRoutes {
    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
    const val WAZE_PACKAGE = "com.waze"

    /** Starts driving directions in Google Maps. */
    fun googleMapsUri(destination: NavigationDestination): String =
        "google.navigation:q=${coordinates(destination)}&mode=d"

    /** Starts navigation in Waze. */
    fun wazeUri(destination: NavigationDestination): String =
        "https://waze.com/ul?ll=${coordinates(destination)}&navigate=yes"

    /** Shows the place with its name, for any navigation app. */
    fun geoUri(destination: NavigationDestination): String {
        val label = URLEncoder.encode(destination.name, "UTF-8").replace("+", "%20")
        val point = coordinates(destination)
        return "geo:$point?q=$point($label)"
    }

    /** The URI that starts the route fastest in [packageName]. */
    fun routeUriFor(packageName: String, destination: NavigationDestination): String = when (packageName) {
        GOOGLE_MAPS_PACKAGE -> googleMapsUri(destination)
        WAZE_PACKAGE -> wazeUri(destination)
        else -> geoUri(destination)
    }

    /** Six decimals is about 10 cm, with a dot whatever the phone's language. */
    private fun coordinates(destination: NavigationDestination): String =
        String.format(Locale.ROOT, "%.6f,%.6f", destination.latitude, destination.longitude)
}
