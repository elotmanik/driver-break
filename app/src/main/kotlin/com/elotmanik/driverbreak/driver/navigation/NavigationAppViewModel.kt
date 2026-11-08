package com.elotmanik.driverbreak.driver.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface NavigationAppUiState {
    data object Loading : NavigationAppUiState

    /**
     * [apps] can be empty. [selectedPackage] is the app the hand-off will open:
     * the driver's choice, or the only app installed. Null when several apps are
     * installed and none was chosen.
     */
    data class Ready(val apps: List<NavigationApp>, val selectedPackage: String?) : NavigationAppUiState
}

/** The choice of navigation app, made on the driver home while the car is stopped. */
class NavigationAppViewModel(
    private val repository: NavigationAppRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<NavigationAppUiState>(NavigationAppUiState.Loading)
    val uiState: StateFlow<NavigationAppUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null

    /** Lists the apps again, since the driver may have installed or removed one meanwhile. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val apps = repository.installedApps()
            _uiState.value = ready(apps)
        }
    }

    fun onChoose(packageName: String) {
        val state = _uiState.value as? NavigationAppUiState.Ready ?: return
        if (state.apps.none { it.packageName == packageName }) return
        repository.choose(packageName)
        _uiState.value = ready(state.apps)
    }

    private fun ready(apps: List<NavigationApp>): NavigationAppUiState.Ready {
        val target = resolveNavigationTarget(apps, repository.chosenPackage())
        return NavigationAppUiState.Ready(apps, (target as? NavigationTarget.App)?.packageName)
    }

    companion object {
        val Factory = appViewModelFactory { NavigationAppViewModel(it.navigationAppRepository) }
    }
}
