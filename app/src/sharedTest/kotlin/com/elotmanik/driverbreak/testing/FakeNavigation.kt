package com.elotmanik.driverbreak.testing

import com.elotmanik.driverbreak.driver.navigation.NavigationApp
import com.elotmanik.driverbreak.driver.navigation.NavigationAppRepository
import com.elotmanik.driverbreak.driver.navigation.NavigationDestination
import com.elotmanik.driverbreak.driver.navigation.NavigationHandoff
import com.elotmanik.driverbreak.driver.navigation.RouteStart
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.CopyOnWriteArrayList

/** Records each route started. With [gate], [startRoute] waits until it completes. */
class FakeNavigationHandoff(
    var result: RouteStart = RouteStart.STARTED,
    private val gate: CompletableDeferred<Unit>? = null,
) : NavigationHandoff {
    val routes: MutableList<NavigationDestination> = CopyOnWriteArrayList()

    override suspend fun startRoute(destination: NavigationDestination): RouteStart {
        routes += destination
        gate?.await()
        return result
    }
}

class FakeNavigationAppRepository(
    var apps: List<NavigationApp> = emptyList(),
    private var chosen: String? = null,
) : NavigationAppRepository {
    var listCount = 0
        private set

    override suspend fun installedApps(): List<NavigationApp> {
        listCount++
        return apps
    }

    override fun chosenPackage(): String? = chosen

    override fun choose(packageName: String) {
        chosen = packageName
    }
}
