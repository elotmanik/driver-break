package com.elotmanik.driverbreak.driver.navigation

import com.elotmanik.driverbreak.testing.FakeNavigationAppRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NavigationAppViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val maps = NavigationApp(NavigationRoutes.GOOGLE_MAPS_PACKAGE, "Maps")
    private val waze = NavigationApp(NavigationRoutes.WAZE_PACKAGE, "Waze")

    @Test
    fun nothingIsListedBeforeTheScreenAsks() = runTest {
        val vm = NavigationAppViewModel(FakeNavigationAppRepository(listOf(maps)))

        assertEquals(NavigationAppUiState.Loading, vm.uiState.value)
    }

    @Test
    fun severalAppsWithoutAChoiceSelectNone() = runTest {
        val vm = NavigationAppViewModel(FakeNavigationAppRepository(listOf(maps, waze)))

        vm.refresh()

        assertEquals(NavigationAppUiState.Ready(listOf(maps, waze), selectedPackage = null), vm.uiState.value)
    }

    @Test
    fun choosingAnAppSelectsAndStoresIt() = runTest {
        val repository = FakeNavigationAppRepository(listOf(maps, waze))
        val vm = NavigationAppViewModel(repository)
        vm.refresh()

        vm.onChoose(waze.packageName)

        assertEquals(NavigationAppUiState.Ready(listOf(maps, waze), waze.packageName), vm.uiState.value)
        assertEquals(waze.packageName, repository.chosenPackage())
    }

    @Test
    fun anAppNotListedCannotBeChosen() = runTest {
        val repository = FakeNavigationAppRepository(listOf(maps, waze))
        val vm = NavigationAppViewModel(repository)
        vm.refresh()

        vm.onChoose("org.example.gone")

        assertEquals(null, repository.chosenPackage())
    }

    @Test
    fun refreshingPicksUpAnAppInstalledMeanwhile() = runTest {
        val repository = FakeNavigationAppRepository(listOf(maps), chosen = waze.packageName)
        val vm = NavigationAppViewModel(repository)
        vm.refresh()
        assertEquals(NavigationAppUiState.Ready(listOf(maps), maps.packageName), vm.uiState.value)

        repository.apps = listOf(maps, waze)
        vm.refresh()

        assertEquals(NavigationAppUiState.Ready(listOf(maps, waze), waze.packageName), vm.uiState.value)
    }
}
