package com.elotmanik.driverbreak.merchant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpScreen
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpViewModel

object MerchantHomeTestTags {
    /** On every merchant home state. */
    const val SCREEN = "merchantHomeScreen"
}

/**
 * Merchant landing screen: the restaurant sign-up (#9) while the merchant
 * has no restaurant, then the dashboard (#10), which marks a restaurant
 * still waiting for the admin's validation.
 */
@Composable
fun MerchantHomeScreen(
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MerchantHomeViewModel = viewModel(factory = MerchantHomeViewModel.Factory),
    signUpViewModelFactory: ViewModelProvider.Factory = MerchantSignUpViewModel.Factory,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Box(modifier.testTag(MerchantHomeTestTags.SCREEN)) {
        when (val current = state) {
            MerchantHomeUiState.Loading -> LoadingWithSignOut(onSignOut)
            MerchantHomeUiState.SignUp -> MerchantSignUpScreen(
                onSignOut = onSignOut,
                viewModelFactory = signUpViewModelFactory,
            )
            MerchantHomeUiState.Dashboard -> MerchantDashboardScreen(onSignOut = onSignOut)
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
