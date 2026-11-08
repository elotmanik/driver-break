package com.elotmanik.driverbreak.driver.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationRoutesTest {

    private val marco = NavigationDestination("Chez Marco & fils", 45.7527, 4.8501)
    private val maps = NavigationApp(NavigationRoutes.GOOGLE_MAPS_PACKAGE, "Maps")
    private val waze = NavigationApp(NavigationRoutes.WAZE_PACKAGE, "Waze")

    @Test
    fun googleMapsStartsDrivingDirectionsToTheRestaurant() {
        assertEquals(
            "google.navigation:q=45.752700,4.850100&mode=d",
            NavigationRoutes.routeUriFor(NavigationRoutes.GOOGLE_MAPS_PACKAGE, marco),
        )
    }

    @Test
    fun wazeStartsNavigationToTheRestaurant() {
        assertEquals(
            "https://waze.com/ul?ll=45.752700,4.850100&navigate=yes",
            NavigationRoutes.routeUriFor(NavigationRoutes.WAZE_PACKAGE, marco),
        )
    }

    @Test
    fun anyOtherAppGetsTheNamedGeoPlace() {
        assertEquals(
            "geo:45.752700,4.850100?q=45.752700,4.850100(Chez%20Marco%20%26%20fils)",
            NavigationRoutes.routeUriFor("org.example.nav", marco),
        )
    }

    @Test
    fun coordinatesUseADotWhateverTheLanguage() {
        val previous = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.FRANCE)
        try {
            assertEquals(
                "google.navigation:q=45.752700,4.850100&mode=d",
                NavigationRoutes.googleMapsUri(marco),
            )
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }

    @Test
    fun theChosenAppWinsWhileInstalled() {
        assertEquals(
            NavigationTarget.App(NavigationRoutes.WAZE_PACKAGE),
            resolveNavigationTarget(listOf(maps, waze), NavigationRoutes.WAZE_PACKAGE),
        )
    }

    @Test
    fun aSingleAppNeedsNoChoice() {
        assertEquals(NavigationTarget.App(maps.packageName), resolveNavigationTarget(listOf(maps), null))
    }

    @Test
    fun anUninstalledChoiceFallsBackToTheOnlyApp() {
        assertEquals(
            NavigationTarget.App(maps.packageName),
            resolveNavigationTarget(listOf(maps), NavigationRoutes.WAZE_PACKAGE),
        )
    }

    @Test
    fun severalAppsWithoutAChoiceOpenNothing() {
        assertEquals(NavigationTarget.NotChosen, resolveNavigationTarget(listOf(maps, waze), null))
    }

    @Test
    fun anUninstalledChoiceWithSeveralAppsLeftOpensNothing() {
        val other = NavigationApp("org.example.nav", "Autre")
        assertEquals(
            NavigationTarget.NotChosen,
            resolveNavigationTarget(listOf(maps, other), NavigationRoutes.WAZE_PACKAGE),
        )
    }

    @Test
    fun noAppMeansNoRoute() {
        assertEquals(NavigationTarget.None, resolveNavigationTarget(emptyList(), NavigationRoutes.WAZE_PACKAGE))
    }
}
