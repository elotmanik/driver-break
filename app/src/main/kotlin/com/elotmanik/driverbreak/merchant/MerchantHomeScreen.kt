package com.elotmanik.driverbreak.merchant

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.core.ui.LoadingScreen
import com.elotmanik.driverbreak.core.ui.MessageScreen
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardScreen
import com.elotmanik.driverbreak.merchant.home.MerchantHomeUiState
import com.elotmanik.driverbreak.merchant.home.MerchantHomeViewModel
import com.elotmanik.driverbreak.merchant.scan.MerchantScanScreen
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpScreen
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpViewModel

object MerchantHomeTestTags {
    /** On every merchant home state. */
    const val SCREEN = "merchantHomeScreen"
}

/**
 * Merchant landing screen: the restaurant sign-up while the merchant has no
 * restaurant, then the dashboard. From a restaurant card, the QR scan replaces
 * the dashboard until the merchant comes back, which stops the camera.
 */
@Composable
fun MerchantHomeScreen(
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MerchantHomeViewModel = viewModel(factory = MerchantHomeViewModel.Factory),
    signUpViewModelFactory: ViewModelProvider.Factory = MerchantSignUpViewModel.Factory,
) {
    var scanningRestaurantId by rememberSaveable { mutableStateOf<String?>(null) }
    var scanSession by rememberSaveable { mutableIntStateOf(0) }
    val restaurantId = scanningRestaurantId
    if (restaurantId != null) {
        BackHandler { scanningRestaurantId = null }
        MerchantScanScreen(
            restaurantId = restaurantId,
            sessionKey = scanSession,
            onBack = { scanningRestaurantId = null },
            onSignOut = onSignOut,
            modifier = modifier,
        )
        return
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Box(modifier.testTag(MerchantHomeTestTags.SCREEN)) {
        when (val current = state) {
            MerchantHomeUiState.Loading -> LoadingWithSignOut(onSignOut)
            MerchantHomeUiState.SignUp -> MerchantSignUpScreen(
                onSignOut = onSignOut,
                viewModelFactory = signUpViewModelFactory,
            )
            MerchantHomeUiState.Dashboard -> MerchantDashboardScreen(
                onScanRestaurant = { id ->
                    scanSession += 1
                    scanningRestaurantId = id
                },
                onSignOut = onSignOut,
            )
            is MerchantHomeUiState.Failed -> MessageScreen(
                title = null,
                message = stringResource(current.errorRes),
                onRetry = viewModel::onRetry,
                onSignOut = onSignOut,
            )
        }
    }
}

/** Offline with no restaurant cached, loading can last: the merchant can still sign out. */
@Composable
private fun LoadingWithSignOut(onSignOut: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LoadingScreen()
        SignOutButton(
            onSignOut = onSignOut,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp),
        )
    }
}
