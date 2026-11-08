package com.elotmanik.driverbreak.driver

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.driver.navigation.NavigationApp
import com.elotmanik.driverbreak.driver.navigation.NavigationAppPicker
import com.elotmanik.driverbreak.driver.navigation.NavigationAppTestTags
import com.elotmanik.driverbreak.driver.navigation.NavigationAppViewModel
import com.elotmanik.driverbreak.driver.navigation.NavigationRoutes
import com.elotmanik.driverbreak.testing.FakeNavigationAppRepository
import com.elotmanik.driverbreak.testing.waitForTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The real picker and ViewModel with a fake list of installed apps. */
@RunWith(AndroidJUnit4::class)
class NavigationAppPickerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val maps = NavigationApp(NavigationRoutes.GOOGLE_MAPS_PACKAGE, "Maps")
    private val waze = NavigationApp(NavigationRoutes.WAZE_PACKAGE, "Waze")

    private fun showPicker(repository: FakeNavigationAppRepository) {
        val viewModel = NavigationAppViewModel(repository)
        composeRule.setContent {
            DriverBreakTheme { NavigationAppPicker(viewModel = viewModel) }
        }
    }

    @Test
    fun theDriverChoosesAmongTheInstalledApps() {
        val repository = FakeNavigationAppRepository(listOf(maps, waze))
        showPicker(repository)
        composeRule.waitForTag(NavigationAppTestTags.option(waze.packageName))
        composeRule.onNodeWithTag(NavigationAppTestTags.CHOOSE_HINT).assertExists()

        composeRule.onNodeWithTag(NavigationAppTestTags.option(waze.packageName)).performClick()

        composeRule.onNodeWithTag(NavigationAppTestTags.option(waze.packageName)).assertIsSelected()
        composeRule.onNodeWithTag(NavigationAppTestTags.option(maps.packageName)).assertIsNotSelected()
        composeRule.onNodeWithTag(NavigationAppTestTags.CHOOSE_HINT).assertDoesNotExist()
        assertEquals(waze.packageName, repository.chosenPackage())
    }

    @Test
    fun theOnlyInstalledAppIsSelectedWithoutAChoice() {
        showPicker(FakeNavigationAppRepository(listOf(waze)))
        composeRule.waitForTag(NavigationAppTestTags.option(waze.packageName))

        composeRule.onNodeWithTag(NavigationAppTestTags.option(waze.packageName)).assertIsSelected()
    }

    @Test
    fun withoutANavigationAppTheDriverIsToldToInstallOne() {
        showPicker(FakeNavigationAppRepository(emptyList()))

        composeRule.waitForTag(NavigationAppTestTags.NONE_INSTALLED)
    }
}
