package com.elotmanik.driverbreak.merchant.signup

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.ui.ErrorText
import com.elotmanik.driverbreak.core.ui.SignOutButton
import com.elotmanik.driverbreak.core.ui.theme.DriverBreakTheme

object MerchantSignUpTestTags {
    const val SCREEN = "merchantSignUpScreen"
    const val NAME = "merchantSignUpName"
    const val ADDRESS = "merchantSignUpAddress"
    const val PARKING_INFO = "merchantSignUpParkingInfo"
    const val OFFER_TEXT = "merchantSignUpOfferText"
    const val OFFER_ACTIVE = "merchantSignUpOfferActive"
    const val SUBMIT = "merchantSignUpSubmit"
}

@Composable
fun MerchantSignUpScreen(
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    viewModelFactory: ViewModelProvider.Factory = MerchantSignUpViewModel.Factory,
    viewModel: MerchantSignUpViewModel = viewModel(factory = viewModelFactory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MerchantSignUpContent(
        state = state,
        onNameChange = viewModel::onNameChange,
        onAddressChange = viewModel::onAddressChange,
        onParkingInfoChange = viewModel::onParkingInfoChange,
        onOfferTextChange = viewModel::onOfferTextChange,
        onOfferActiveChange = viewModel::onOfferActiveChange,
        onSubmit = viewModel::onSubmit,
        onSignOut = onSignOut,
        modifier = modifier,
    )
}

@Composable
fun MerchantSignUpContent(
    state: MerchantSignUpUiState,
    onNameChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onParkingInfoChange: (String) -> Unit,
    onOfferTextChange: (String) -> Unit,
    onOfferActiveChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !state.isSaving
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .testTag(MerchantSignUpTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.merchant_signup_title), style = MaterialTheme.typography.headlineSmall)
        Text(text = stringResource(R.string.merchant_signup_intro), style = MaterialTheme.typography.bodyMedium)
        FormField(
            value = state.name,
            onValueChange = onNameChange,
            label = R.string.merchant_signup_name_label,
            enabled = enabled,
            tag = MerchantSignUpTestTags.NAME,
        )
        FormField(
            value = state.address,
            onValueChange = onAddressChange,
            label = R.string.merchant_signup_address_label,
            supporting = R.string.merchant_signup_address_hint,
            enabled = enabled,
            tag = MerchantSignUpTestTags.ADDRESS,
        )
        FormField(
            value = state.parkingInfo,
            onValueChange = onParkingInfoChange,
            label = R.string.merchant_signup_parking_label,
            supporting = R.string.merchant_signup_parking_hint,
            enabled = enabled,
            tag = MerchantSignUpTestTags.PARKING_INFO,
        )
        FormField(
            value = state.offerText,
            onValueChange = onOfferTextChange,
            label = R.string.merchant_signup_offer_label,
            supporting = R.string.merchant_signup_offer_hint,
            enabled = enabled,
            tag = MerchantSignUpTestTags.OFFER_TEXT,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.merchant_signup_offer_active),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = state.offerActive,
                onCheckedChange = onOfferActiveChange,
                enabled = enabled,
                modifier = Modifier.testTag(MerchantSignUpTestTags.OFFER_ACTIVE),
            )
        }
        ErrorText(messageRes = state.errorRes)
        Button(
            onClick = onSubmit,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(MerchantSignUpTestTags.SUBMIT),
        ) {
            Text(stringResource(R.string.merchant_signup_submit))
        }
        if (state.isSaving) {
            CircularProgressIndicator()
        }
        SignOutButton(onSignOut = onSignOut)
    }
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    enabled: Boolean,
    tag: String,
    @StringRes supporting: Int? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        supportingText = supporting?.let { { Text(stringResource(it)) } },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    )
}

@Preview(showBackground = true)
@Composable
private fun MerchantSignUpContentPreview() {
    DriverBreakTheme {
        MerchantSignUpContent(
            state = MerchantSignUpUiState(name = "Chez Marco", address = "12 rue de la République, Lyon"),
            onNameChange = {},
            onAddressChange = {},
            onParkingInfoChange = {},
            onOfferTextChange = {},
            onOfferActiveChange = {},
            onSubmit = {},
            onSignOut = {},
        )
    }
}
