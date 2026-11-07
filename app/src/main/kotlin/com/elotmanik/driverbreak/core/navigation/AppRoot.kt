package com.elotmanik.driverbreak.core.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.account.AdminAccountScreen
import com.elotmanik.driverbreak.account.qr.DriverQrScreen
import com.elotmanik.driverbreak.account.role.RoleSelectionScreen
import com.elotmanik.driverbreak.account.signin.SignInScreen
import com.elotmanik.driverbreak.core.ui.LoadingScreen
import com.elotmanik.driverbreak.core.ui.MessageScreen
import com.elotmanik.driverbreak.driver.home.DriverHomeScreen
import com.elotmanik.driverbreak.merchant.MerchantHomeScreen

/** App root: shows sign-in, role selection or the home screen for the user's role. */
@Composable
fun AppRoot(viewModel: RootViewModel = viewModel(factory = RootViewModel.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onSignOut = viewModel::onSignOut
    Scaffold { innerPadding ->
        val modifier = Modifier.padding(innerPadding)
        SessionScope(sessionKey = state.sessionKey) {
            RootScreen(state.screen, onSignOut, modifier)
        }
    }
}

@Composable
private fun RootScreen(screen: RootUiState, onSignOut: () -> Unit, modifier: Modifier) {
    when (val current = screen) {
        RootUiState.Loading -> LoadingScreen(modifier)
        RootUiState.SignedOut -> SignInScreenHost(modifier)
        RootUiState.ChoosingRole -> RoleSelectionScreenHost(onSignOut, modifier)
        RootUiState.Driver -> DriverHost(onSignOut, modifier)
        RootUiState.Merchant -> MerchantHomeScreen(onSignOut = onSignOut, modifier = modifier)
        RootUiState.Admin -> AdminAccountScreen(onSignOut = onSignOut, modifier = modifier)
        is RootUiState.Failed -> MessageScreen(
            title = null,
            message = stringResource(current.errorRes),
            onSignOut = onSignOut,
            modifier = modifier,
        )
    }
}

@Composable
private fun SignInScreenHost(modifier: Modifier) {
    Box(modifier) { SignInScreen() }
}

@Composable
private fun RoleSelectionScreenHost(onSignOut: () -> Unit, modifier: Modifier) {
    Box(modifier) { RoleSelectionScreen(onSignOut = onSignOut) }
}

@Composable
private fun DriverHost(onSignOut: () -> Unit, modifier: Modifier) {
    var showQr by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        if (showQr) {
            BackHandler { showQr = false }
            DriverQrScreen(onBack = { showQr = false }, onSignOut = onSignOut)
        } else {
            DriverHomeScreen(onShowQr = { showQr = true }, onSignOut = onSignOut)
        }
    }
}
