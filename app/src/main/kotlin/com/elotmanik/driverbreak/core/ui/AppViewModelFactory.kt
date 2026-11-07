package com.elotmanik.driverbreak.core.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.elotmanik.driverbreak.DriverBreakApplication
import com.elotmanik.driverbreak.core.AppContainer

/** A ViewModel factory that builds the ViewModel from the app's [AppContainer]. */
inline fun <reified VM : ViewModel> appViewModelFactory(
    crossinline create: (AppContainer) -> VM,
): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        val application = this[APPLICATION_KEY] as DriverBreakApplication
        create(application.container)
    }
}
