package com.elotmanik.driverbreak.merchant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.LoadingScreen
import com.elotmanik.driverbreak.core.ui.MessageScreen
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme
import com.elotmanik.driverbreak.merchant.home.MerchantHomeUiState
import com.elotmanik.driverbreak.merchant.home.MerchantHomeViewModel
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpScreen
import com.elotmanik.driverbreak.merchant.signup.MerchantSignUpViewModel

object MerchantHomeTestTags {
    /** On every merchant home state. */
    const val SCREEN = "merchantHomeScreen"
    const val PENDING = "merchantHomePending"
    const val VALIDATED = "merchantHomeValidated"
}

/**
 * Merchant landing screen: the restaurant sign-up, then the restaurant's
 * validation status. The dashboard (#10) replaces the validated status.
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
            is MerchantHomeUiState.Pending -> RestaurantStatus(
                title = stringResource(R.string.merchant_pending_title),
                name = current.name,
                address = current.address,
                message = stringResource(R.string.merchant_pending_body),
                tag = MerchantHomeTestTags.PENDING,
                onSignOut = onSignOut,
            )
            is MerchantHomeUiState.Validated -> RestaurantStatus(
                title = stringResource(R.string.merchant_validated_title),
                name = current.name,
                address = current.address,
                message = stringResource(
                    if (current.offerActive) R.string.merchant_validated_body else R.string.merchant_validated_offer_off,
                ),
                tag = MerchantHomeTestTags.VALIDATED,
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

@Composable
private fun RestaurantStatus(
    title: String,
    name: String,
    address: String,
    message: String,
    tag: String,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(text = name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(text = address, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Text(text = message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        SignOutButton(onSignOut = onSignOut)
    }
}

@Preview(showBackground = true)
@Composable
private fun RestaurantStatusPreview() {
    DriverBreakTheme {
        RestaurantStatus(
            title = stringResource(R.string.merchant_pending_title),
            name = "Chez Marco",
            address = "12 rue de la République, Lyon",
            message = stringResource(R.string.merchant_pending_body),
            tag = MerchantHomeTestTags.PENDING,
            onSignOut = {},
        )
    }
}
